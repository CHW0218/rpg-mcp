package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lore.ground.Ground;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.report.Chronicle;
import lore.strategic.shared.Names;
import se.hirt.mcp.rpg.protocol.Ref;

/** The maps returned to the model (code design stage 2, section 6). */
final class WorldView {
	static final int RECENT_MONTHS = 24, REALM_EVENTS = 20, HISTORY_LINES = 60, STARTING_TOWNS = 6;
	static final int NEWS_MONTHS = 12, NEWS_ITEMS = 8, SMALL_NEWS_DAYS = 8;

	/** Numbers in words by fixed bands: a value at or above the n-th threshold takes word n + 1. */
	enum Scale {
		STEP(new double[] {2, 3, 4, 5}, "failing", "waning", "steady", "rising", "at its height"),
		PROSPERITY(new double[] {3, 5, 7, 9}, "destitute", "poor", "modest", "rich", "flourishing"),
		DEVASTATION(new double[] {10, 35, 65}, "untouched", "scarred", "wasted", "ruined"),
		UNREST(new double[] {20, 45, 70}, "calm", "restless", "seething", "near revolt"),
		LEGITIMACY(new double[] {25, 50, 75}, "doubted", "uneasy", "accepted", "unquestioned"),
		EXHAUSTION(new double[] {5, 10, 15}, "fresh", "strained", "weary", "spent");

		private final double[] thresholds;
		private final String[] words;

		Scale(double[] thresholds, String ... words) {
			this.thresholds = thresholds;
			this.words = words;
		}

		String word(double value) {
			int i = 0;
			while (i < thresholds.length && value >= thresholds[i]) {
				i++;
			}
			return words[i];
		}

		String of(double value) {
			return word(value) + " (" + Math.round(value) + ")";
		}
	}

	/** The provinces and realms an event names. */
	record Named(List<Integer> provinces, List<Integer> realms) {
	}

	private WorldView() {
	}

	/** GENERATE: the peoples, the living realms, the deep wild and six starting towns. */
	static Map<String, Object> summary(World w) {
		var m = new LinkedHashMap<String, Object>();
		m.put("seed", w.seed);
		m.put("year", w.year());
		m.put("peoples", IntStream.range(0, WorldTuning.PEOPLES).mapToObj(i -> Names.people(i) + ": the most in "
				+ provinceNames(w, p -> p.majority() == i).size() + " provinces").toList());
		m.put("realms", realmLines(w, false));
		m.put("companies", realmLines(w, true));
		m.put("deep_wild", provinceNames(w, Province::wild));
		m.put("starting_towns", startingTowns(w));
		return m;
	}

	/** HERE and PROVINCE: a province as it stands, with location refs from {@code bound}. */
	static Map<String, Object> province(World w, Map<String, Long> bound, int id) {
		Province p = w.provinces[id];
		Realm owner = w.realm(p.owner);
		var m = new LinkedHashMap<String, Object>();
		m.put("province", p.name);
		m.put("owner", owner == null ? "no one" : realmName(owner));
		if (p.wild()) {
			m.put("deep_wild", true);
		}
		if (owner != null) {
			m.put("ruler", ruler(w, owner));
			m.put("step", Scale.STEP.of(owner.step));
			m.put("war", wars(w, owner));
		}
		if (p.occupied()) {
			m.put("held_by", realmName(w.realm(p.controller)));
		}
		if (p.siege != null) {
			m.put("besieged_by", realmName(w.realm(p.siege.besieger)));
		}
		m.put("prosperity", Scale.PROSPERITY.of(p.prosperity));
		m.put("devastation", Scale.DEVASTATION.of(p.devastation));
		m.put("unrest", Scale.UNREST.of(p.unrest));
		m.put("bands", Ground.bands(w, id).stream().map(b -> realmName(w.realm(b.realm())) + ": " + b.size() + " men"
				+ (b.leader().isEmpty() ? "" : " under " + b.leader()) + ", " + b.doing()).toList());
		m.put("events", lines(w, n -> n.provinces.contains(id) || n.realms.contains(p.owner),
				w.month - RECENT_MONTHS + 1, Integer.MAX_VALUE, true));
		m.put("region", Ref.ofNullable(Ref.LOCATION, bound.get("p" + id)));
		m.put("terrain", p.terrain.name().toLowerCase());
		m.put("places",
				Ground.places(w, id).stream().map(place -> place.name() + " (" + place.kind().name().toLowerCase()
						+ "): " + Ref.ofNullable(Ref.LOCATION, bound.get(place.key()))).toList());
		m.put("neighbours", Ground.routes(w).stream().filter(r -> r.from() == id || r.to() == id).map(r -> {
			Province n = w.provinces[r.from() == id ? r.to() : r.from()];
			return n.name + " (" + ownerName(w, n) + "), " + r.days() + " days";
		}).toList());
		return m;
	}

	/**
	 * HERE's news: the events of the last 12 months not naming the province or its owner that have
	 * reached it by road, newest arrival first (code design stage 3, section 1).
	 */
	static List<Map<String, Object>> news(World w, int[][] days, int id, long clock) {
		record Heard(long arrival, String text) {
		}
		int owner = w.provinces[id].owner;
		List<Heard> heard = new ArrayList<>();
		List<Event> events = w.log.events();
		for (int e = events.size() - 1; e >= 0 && events.get(e).month() > w.month - NEWS_MONTHS; e--) {
			Event event = events.get(e);
			Named n = named(event);
			int from = source(w, days, n, id);
			if (from == World.NONE || n.provinces.contains(id) || n.realms.contains(owner)
					|| (event.minor() && days[from][id] > SMALL_NEWS_DAYS)) {
				continue;
			}
			long arrival = WorldStore.eventMinute(event.month(), e)
					+ days[from][id] * (long) WorldStore.MINUTES_PER_DAY;
			if (arrival <= clock) {
				heard.add(new Heard(arrival, Chronicle.line(w, event)));
			}
		}
		return heard.stream().sorted(Comparator.comparingLong(Heard::arrival).reversed()).limit(NEWS_ITEMS).map(h -> {
			var m = new LinkedHashMap<String, Object>();
			m.put("text", h.text);
			m.put("days_ago", (clock - h.arrival) / WorldStore.MINUTES_PER_DAY);
			return (Map<String, Object>) m;
		}).toList();
	}

	/** The named province nearest to {@code to}, else the first named realm's capital, or NONE. */
	private static int source(World w, int[][] days, Named n, int to) {
		if (n.provinces.isEmpty()) {
			Realm r = n.realms.isEmpty() ? null : w.realm(n.realms.getFirst());
			return r == null ? World.NONE : r.capital;
		}
		return n.provinces.stream().min(Comparator.comparingInt(p -> days[p][to])).orElseThrow();
	}

	/** MAP: every province and every living realm in one line. */
	static Map<String, Object> map(World w) {
		var m = new LinkedHashMap<String, Object>();
		m.put("provinces", Arrays.stream(w.provinces).map(p -> p.name + ": " + ownerName(w, p)
				+ (p.wild() ? "" : ", town of " + p.name) + (p.fort > 0 ? ", fort" : "")).toList());
		m.put("realms", realmLines(w, false));
		m.put("companies", realmLines(w, true));
		return m;
	}

	/** REALM: numbers in words, ruler, kin, wars, truces, alliances, provinces, events. */
	static Map<String, Object> realm(World w, Realm r) {
		var m = new LinkedHashMap<String, Object>();
		m.put("realm", realmName(r) + (r.alive ? "" : ", fallen"));
		m.put("ruler", ruler(w, r));
		m.put("kin", r.kin.stream().map(k -> w.person(k).name).toList());
		m.put("step", Scale.STEP.of(r.step));
		m.put("legitimacy", Scale.LEGITIMACY.of(r.legitimacy));
		m.put("exhaustion", Scale.EXHAUSTION.of(r.exhaustion));
		m.put("treasury", r.treasury);
		m.put("armies", w.armiesOf(r.id).stream().map(a -> a.size + " men").toList());
		m.put("war", wars(w, r));
		m.put("truces", r.truces.entrySet().stream().filter(t -> t.getValue() > w.month)
				.map(t -> w.realm(t.getKey()).name + " until year " + (t.getValue() / WorldTuning.MONTHS_PER_YEAR + 1))
				.toList());
		m.put("alliances", r.alliances.stream().map(a -> w.realm(a).name).toList());
		m.put("provinces", provinceNames(w, p -> p.owner == r.id));
		m.put("events", lines(w, n -> n.realms.contains(r.id), World.NEVER, REALM_EVENTS, false));
		return m;
	}

	/**
	 * The last {@code limit} lines from {@code fromMonth} that name what is asked, oldest first.
	 */
	static List<String> lines(World w, Predicate<Named> naming, int fromMonth, int limit, boolean small) {
		List<String> out = new ArrayList<>();
		for (Event e : w.log.events()) {
			if ((small || !e.minor()) && e.month() >= fromMonth && naming.test(named(e))) {
				out.add(Chronicle.line(w, e));
			}
		}
		return out.subList(Math.max(0, out.size() - limit), out.size());
	}

	static Named named(Event e) {
		return switch (e) {
		case Event.WarDeclared x -> at(x.province(), x.attacker(), x.defender());
		case Event.AllyJoined x -> at(World.NONE, x.ally(), x.leader());
		case Event.CallRefused x -> at(World.NONE, x.ally(), x.leader());
		case Event.Battle x -> at(x.province(), x.winner(), x.loser());
		case Event.LeaderKilled x -> at(x.province(), x.realm());
		case Event.SiegeWon x -> at(x.province(), x.realm());
		case Event.Peace x -> new Named(x.provinces(), List.of(x.winner(), x.loser()));
		case Event.Annexed x -> at(World.NONE, x.winner(), x.loser());
		case Event.RealmFell x -> at(World.NONE, x.realm());
		case Event.Revolt x -> at(x.province(), x.realm());
		case Event.RevoltCrushed x -> at(x.province(), x.realm());
		case Event.Defected x -> at(x.province(), x.realm());
		case Event.RealmFounded x -> at(x.province(), x.realm(), x.company());
		case Event.Succession x -> at(World.NONE, x.realm());
		case Event.Regency x -> at(World.NONE, x.realm());
		case Event.NewHouse x -> at(World.NONE, x.realm());
		case Event.PretenderRose x -> at(World.NONE, x.realm());
		case Event.Usurped x -> at(World.NONE, x.realm());
		case Event.PretenderFell x -> at(World.NONE, x.realm());
		case Event.Partition x -> new Named(x.provinces(), List.of(x.realm(), x.newRealm()));
		case Event.Coup x -> at(World.NONE, x.realm());
		case Event.Alliance x -> at(World.NONE, x.a(), x.b());
		case Event.ClaimPressed x -> at(x.province(), x.realm());
		case Event.Settled x -> at(x.province(), x.realm());
		case Event.Fortified x -> at(x.province(), x.realm());
		case Event.Developed x -> at(x.province(), x.realm());
		case Event.Recruited x -> at(World.NONE, x.realm());
		case Event.GoodYear x -> at(x.province());
		case Event.PolicyChanged x -> at(World.NONE, x.realm());
		case Event.Expelled x -> at(x.province());
		case Event.Plague x -> at(x.province());
		case Event.FailedHarvest x -> at(x.province());
		case Event.Incursion x -> at(x.province(), x.horde());
		case Event.HordeBroken x -> at(World.NONE, x.horde());
		case Event.HordeSettled x -> at(x.province(), x.horde(), x.realm());
		case Event.CompanyRaised x -> at(x.province(), x.company());
		case Event.Contract x -> at(x.province(), x.realm(), x.company(), x.enemy());
		case Event.LairFormed x -> at(x.province());
		case Event.LairCleared x -> at(x.province(), x.company());
		case Event.CompanyLost x -> at(x.province(), x.company());
		case Event.Raid x -> new Named(List.of(x.from(), x.province()), List.of());
		case Event.Uncovered x -> at(x.province());
		case Event.Bankrupt x -> at(World.NONE, x.realm());
		case Event.Declined x -> at(x.province());
		case Event.GreatIncursion x -> at(World.NONE);
		case Event.LostToWild x -> at(x.province());
		case Event.Crowned x -> at(World.NONE, x.realm());
		case Event.Coalition x -> at(World.NONE, x.realm(), x.aggressor());
		case Event.Rose x -> at(World.NONE, x.realm());
		case Event.Waned x -> at(World.NONE, x.realm());
		case Event.EdgeLeft x -> at(x.province(), x.from(), x.to());
		case Event.FellApart x -> at(World.NONE, x.realm());
		};
	}

	private static Named at(int province, int ... realms) {
		return new Named(province == World.NONE ? List.of() : List.of(province),
				Arrays.stream(realms).filter(r -> r != World.NONE).boxed().toList());
	}

	/** Per slot the first free town that fits it; then any town, up to six. */
	private static List<Map<String, Object>> startingTowns(World w) {
		Map<String, BiPredicate<Province, Realm>> slots = new LinkedHashMap<>();
		slots.put("a capital", (p, o) -> o != null && o.kind == RealmKind.KINGDOM && o.capital == p.id);
		slots.put("a free city", (p, o) -> o != null && o.kind == RealmKind.CITY);
		slots.put("a frontier town next to the wild",
				(p, o) -> o != null && Arrays.stream(p.neighbors).anyMatch(n -> w.provinces[n].wild()));
		slots.put("under siege or newly taken", (p, o) -> p.siege != null || w.month - p.ownerSince < RECENT_MONTHS);
		slots.put("in a realm at civil war or in crisis", (p, o) -> o != null
				&& (o.crisisUntil > w.month || w.living().stream().anyMatch(x -> x.pretenderOf == o.id)));
		slots.put("a quiet town", (p, o) -> o != null && wars(w, o).equals("at peace")
				&& p.unrest < Scale.UNREST.thresholds[0] && p.devastation < Scale.DEVASTATION.thresholds[0]);
		List<Map<String, Object>> out = new ArrayList<>();
		for (var slot : slots.entrySet()) {
			pick(w, slot.getKey(), slot.getValue(), out);
		}
		while (out.size() < STARTING_TOWNS && pick(w, "a town", (p, o) -> true, out)) {
			// each pick adds one town
		}
		return out;
	}

	private static boolean pick(World w, String why, BiPredicate<Province, Realm> fits, List<Map<String, Object>> out) {
		for (Province p : w.provinces) {
			Realm o = w.realm(p.owner);
			if (!p.wild() && out.stream().noneMatch(t -> t.get("town").equals(p.name)) && fits.test(p, o)) {
				var m = new LinkedHashMap<String, Object>();
				m.put("town", p.name);
				m.put("why", why);
				m.put("situation", List.of(o == null ? "Held by no realm." : "Held by " + realmLine(w, o) + ".",
						"Prosperity " + Scale.PROSPERITY.of(p.prosperity) + ", devastation "
								+ Scale.DEVASTATION.of(p.devastation) + ", unrest " + Scale.UNREST.of(p.unrest)
								+ (p.siege == null ? "." : "; besieged by " + w.realm(p.siege.besieger).name + ".")));
				out.add(m);
				return true;
			}
		}
		return false;
	}

	/** The living companies, or the living realms that are not companies, one line each. */
	private static List<String> realmLines(World w, boolean companies) {
		return w.living().stream().filter(r -> (r.kind == RealmKind.COMPANY) == companies).map(r -> realmLine(w, r))
				.toList();
	}

	private static String realmLine(World w, Realm r) {
		int n = provinceNames(w, p -> p.owner == r.id).size();
		return realmName(r) + ", " + ruler(w, r) + ", " + n + (n == 1 ? " province, " : " provinces, ")
				+ Scale.STEP.word(r.step) + ", " + wars(w, r);
	}

	/** Every realm's name says its kind except a pretender's party. */
	private static String realmName(Realm r) {
		return r.name + (r.pretenderOf == World.NONE ? "" : " (a pretender's following)");
	}

	private static String ownerName(World w, Province p) {
		return p.owner != World.NONE ? w.realm(p.owner).name : p.wild() ? "deep wild" : "no realm";
	}

	private static String ruler(World w, Realm r) {
		Person p = w.person(r.ruler);
		return p == null ? "no ruler"
				: (r.kind.landed() ? "ruled by " : "led by ") + p.name
						+ (p.house == World.NONE ? "" : " of " + w.houses.get(p.house).name()) + ", aged "
						+ p.age(w.month) + (r.regency ? " under a regency" : "");
	}

	/** "at war with A, B" or "at peace". */
	private static String wars(World w, Realm r) {
		TreeSet<Integer> enemies = new TreeSet<>();
		for (War war : w.wars) {
			if (war.involves(r.id)) {
				enemies.addAll(war.side(!war.onAttackerSide(r.id)));
			}
		}
		return enemies.isEmpty() ? "at peace"
				: "at war with " + String.join(", ", enemies.stream().map(e -> w.realm(e).name).toList());
	}

	private static List<String> provinceNames(World w, Predicate<Province> which) {
		return Arrays.stream(w.provinces).filter(which).map(p -> p.name).toList();
	}
}
