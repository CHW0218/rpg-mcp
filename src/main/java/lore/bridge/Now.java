package lore.bridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.Calendar;
import se.hirt.mcp.rpg.session.GameTime;
import se.hirt.mcp.rpg.world.WorldService;

/**
 * The state every tool result carries (code design stage 6, section 1; stage 7, A1). It writes
 * nothing and never touches the world's dice: it runs after every tool, reads included.
 */
final class Now {
	static final int HERE_PEOPLE = 4, HERE_BANDS = 2, ASKS = 2, OPEN = 5, CHANGED = 3, MEET = 2, MAX_CHARS = 900;
	static final long SECONDS_PER_DAY = 86_400;

	/**
	 * What a `now` is built from. The world object stands for the world's revision (a rewound world
	 * is rebuilt) and the last journal entry for any change of the engine's own, such as work
	 * taken.
	 */
	private record Key(World world, long clock, long location, long journal) {
	}

	private record Built(Key key, Map<String, Object> now) {
	}

	/**
	 * The last `now` built, by campaign: a function of its key alone, kept so that a read costs
	 * nothing. Used under the database lock.
	 */
	private static final Map<Long, Built> BUILT = new HashMap<>();

	private Now() {
	}

	/** Empty for a campaign without a world or a party outside it. */
	static Optional<Map<String, Object>> of(Tx tx, long cid) {
		int here = WorldSync.here(tx, cid);
		if (here == World.NONE) {
			return Optional.empty();
		}
		Key key = new Key(WorldStore.world(tx, cid), GameTime.currentSeq(tx, cid),
				tx.get("campaign", cid).lng("current_location_id"),
				tx.count("SELECT COALESCE(MAX(id), 0) FROM journal_entry WHERE campaign_id = ?", cid));
		Built last = BUILT.get(cid);
		if (last == null || !last.key.equals(key)) {
			last = new Built(key, build(tx, cid, key, here));
			BUILT.put(cid, last);
		}
		return Optional.of(last.now);
	}

	private static Map<String, Object> build(Tx tx, long cid, Key key, int here) {
		World w = key.world;
		Realm owner = w.realm(w.provinces[here].owner);
		int[][] days = WorldStore.days(tx, cid);
		Row journey = tx
				.queryOne("SELECT * FROM travel_journey WHERE campaign_id = ? AND status IN ('ACTIVE', 'INTERRUPTED')",
						cid)
				.orElse(null);
		// Out of the town, at a site or on the land, the town's people are not here (code design people, fault 2).
		boolean town = WorldService.lineage(tx, key.location).contains(WorldSync.end(WorldSync.bound(tx, cid), here));
		List<Person> people = town ? people(w, here) : List.of();
		List<String> present = new ArrayList<>(
				people.stream().limit(HERE_PEOPLE).map(p -> p.name + ", " + People.office(w, p)).toList());
		Knowledge k = Knowledge.of(tx, cid, here, World.NONE, null, false);
		String name = Name.of(k);
		present.addAll(town ? met(tx, cid, here) : List.of());
		present.addAll(name.equals(Name.STRANGERS) || !town ? List.of() : asks(w, k, here));
		Places.bands(w, here).stream().limit(HERE_BANDS).forEach(present::add);
		var m = new LinkedHashMap<String, Object>();
		m.put("date", Calendar.forCampaign(tx, cid).dateOf(key.clock).get("display"));
		m.put("season", Seasons.means(w));
		m.put("at",
				journey != null ? road(tx, journey)
						: tx.get("location", key.location).str("name") + ", "
								+ (owner == null ? "no realm" : owner.name + " (" + wars(tx, cid, owner) + ")")
								+ "; here the band is called " + name);
		m.put("here", journey != null ? leg(tx, cid, journey) : present);
		m.put("open", open(tx, cid, w));
		m.put("changed", changed(tx, cid, w, days, here, key.clock));
		m.put("can", journey != null ? List.of() : can(tx, cid, w, days, here, people));
		// What can be done goes first, the farthest work first and the ways out kept; then what changed.
		// The people here and the open work are kept.
		for (String list : List.of("can", "changed")) {
			List<String> lines = new ArrayList<>(((List<?>) m.get(list)).stream().map(String::valueOf).toList());
			boolean can = list.equals("can");
			while (Json.write(m).length() > MAX_CHARS && lines.size() > (can ? 1 : 0)) {
				lines.remove(can ? Math.max(0, (int) lines.stream().filter(l -> l.startsWith("take: ")).count() - 1)
						: lines.size() - 1);
				m.put(list, new ArrayList<>(lines));
			}
		}
		return m;
	}

	/**
	 * What the party came to know between the campaign's previous journal entry and now: local
	 * events of the months run and news arrived, work overtaken elsewhere, money paid (code design
	 * stage 7, A1.2). Read from the rows and the world; nothing is remembered.
	 */
	private static List<String> changed(Tx tx, long cid, World w, int[][] days, int here, long clock) {
		Row previous = tx.queryOne("SELECT id, game_seq FROM journal_entry WHERE campaign_id = ? AND game_seq IS NOT "
				+ "NULL ORDER BY id DESC LIMIT 1 OFFSET 1", cid).orElse(null);
		if (previous == null) {
			return List.of();
		}
		long since = previous.lng("game_seq");
		int first = w.log.size();
		while (first > 0 && w.log.events().get(first - 1).month() > WorldStore.month(since)) {
			first--;
		}
		List<String> lines = new ArrayList<>(News.heard(tx, cid, since, clock));
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			int province = Leads.Id.parse(b.worldRef()).place();
			if (b.state().equals(Work.State.OVERTAKEN.name()) && province != here) {
				News.overtaking(w, province, first).ifPresent(lines::add);
			}
		}
		tx.query("SELECT summary FROM event WHERE campaign_id = ? AND type IN ('MONEY_FLOW', 'PARTY_MEMBER_LEFT') "
				+ "AND recorded_journal_id > ? " + "ORDER BY id", cid, previous.id())
				.forEach(r -> lines.add(r.str("summary")));
		return News.capped(lines, CHANGED);
	}

	/**
	 * The wars of the party's own realm as known where it stands (stage 8 review): "at war with A,
	 * B".
	 */
	private static String wars(Tx tx, long cid, Realm owner) {
		Knowledge k = Knowledge.party(tx, cid);
		List<String> enemies = new ArrayList<>();
		k.facts().forEach((key, known) -> {
			if (key.fact() == Ledger.Fact.WAR && known.getLast().value() != World.NONE
					&& (key.a() == owner.id || key.b() == owner.id)) {
				enemies.add(k.w().realm(key.a() == owner.id ? key.b() : key.a()).name);
			}
		});
		return enemies.isEmpty() ? "at peace" : "at war with " + String.join(", ", enemies);
	}

	/** "on the road from X to Y, day n of m" (code design stage 7, A1.3). */
	private static String road(Tx tx, Row journey) {
		long total = journey.lng("total_seconds");
		return "on the road from "
				+ (journey.isNull("from_location_id") ? "here"
						: tx.get("location", journey.lng("from_location_id")).str("name"))
				+ " to " + tx.get("location", journey.lng("to_location_id")).str("name") + ", day "
				+ (journey.lng("elapsed_seconds") / SECONDS_PER_DAY + 1) + " of "
				+ (total + SECONDS_PER_DAY - 1) / SECONDS_PER_DAY;
	}

	/** What is on the leg the party is on, found by the share of the journey travelled. */
	private static List<String> leg(Tx tx, long cid, Row journey) {
		List<Map<?, ?>> legs = journey.list("route_json").stream().<Map<?, ?>> map(l -> (Map<?, ?>) l).toList();
		double travelled = (double) journey.lng("elapsed_seconds") / journey.lng("total_seconds")
				* legs.stream().mapToDouble(l -> ((Number) l.get("minutes")).doubleValue()).sum();
		Map<?, ?> on = legs.getLast();
		for (Map<?, ?> l : legs) {
			travelled -= ((Number) l.get("minutes")).doubleValue();
			if (travelled < 0) {
				on = l;
				break;
			}
		}
		return Bridge.road(tx, cid, Ref.id(on.get("from").toString(), Ref.LOCATION),
				Ref.id(on.get("to").toString(), Ref.LOCATION));
	}

	/** Rulers at their seat and leaders with their army in the province, by realm. */
	private static List<Person> people(World w, int here) {
		List<Person> out = new ArrayList<>();
		for (Realm r : w.living()) {
			Stream.concat(Stream.of(r.ruler), r.generals.stream()).map(w::person)
					.filter(p -> p != null && People.where(w, p) == here).forEach(out::add);
		}
		return out;
	}

	/**
	 * The living local people of the province whom the party has met (code design stage 7, A1.4).
	 */
	private static List<String> met(Tx tx, long cid, int here) {
		List<String> out = new ArrayList<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.LOCAL)) {
			Row c = tx.get("character", Ref.id(b.engineRef(), Ref.CHARACTER));
			if (b.worldRef().startsWith("local:p" + here + ":") && !"DEAD".equals(c.str("life_state"))) {
				out.add(c.str("name") + ", " + b.state());
			}
		}
		return out;
	}

	/**
	 * Where the band has a name, the holders here whose want weighs 3 or more ask for it (code
	 * design wants, section 1; stage 10, section 6).
	 */
	private static List<String> asks(World w, Knowledge k, int here) {
		return Wants.of(k, here).stream().filter(x -> x.weight() >= Wants.ASKS && x.end().lead()
				&& (x.holder().person() == World.NONE || People.where(w, w.person(x.holder().person())) == here))
				.limit(ASKS)
				.map(x -> x.holder().words(w) + " asks for the band: " + sentence(x.cause()) + " (" + x.id() + ")")
				.toList();
	}

	/**
	 * Work taken and not resolved, with any advance; then work resolved and not reported, or what
	 * its payer still owes; then the finds the band carries.
	 */
	private static List<String> open(Tx tx, long cid, World w) {
		List<String> out = new ArrayList<>();
		List<Deeds.Deed> deeds = Deeds.rows(tx, cid);
		List<Wants.Want> debts = Owing.debts(tx, cid, w);
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			boolean taken = b.state().equals(Work.State.TAKEN.name());
			Wants.Want debt = debts.stream().filter(d -> d.id().equals(b.worldRef())).findFirst().orElse(null);
			if (b.state().equals(Work.State.OWED.name())) {
				out.add("the band owes " + debt.from() + " " + debt.gp()
						+ " gp advanced for work it dropped: pay it back at "
						+ w.provinces[debt.holder().province()].name + " (world:ACT claim " + b.engineRef() + ")");
			}
			if (!taken && !b.state().equals(Work.State.RESOLVED.name())) {
				continue;
			}
			if (b.engineRef() == null || b.worldRef().startsWith("delve:")) {
				out.add(b.engineRef() == null ? b.worldRef() + ": done, to be reported"
						: Traces.site(w, Integer.parseInt(Leads.Id.parse(b.worldRef()).about().substring(1))).name()
								+ ": go in and take what it holds (" + b.engineRef() + ")");
				continue;
			}
			Row q = tx.get("quest", Ref.id(b.engineRef(), "quest"));
			Map<String, Object> quest = q.map("payload_json");
			Object notes = quest.get("notes");
			int paid = Bargain.paid(deeds, b.worldRef());
			out.add(sentence(q.str("title")) + ": " + (debt != null
					? debt.from() + " still owes the band " + debt.gp() + " gp"
					: (taken ? "to be dealt with" + (notes == null ? "" : ", then " + notes) : quest.get("objective")
							+ (quest.get("rewards") instanceof Map<?, ?> r ? ", pay " + r.get("gp") + " gp" : ""))
							+ (paid > 0 ? "; " + paid + " gp of it paid in advance" : ""))
					+ " (" + b.engineRef() + ")");
		}
		out.addAll(Owing.held(tx, cid, w));
		Finds.held(w, WorldStore.ledger(tx, cid)).forEach(f -> out.add("carries " + Finds.said(f)));
		return out.subList(0, Math.min(OPEN, out.size()));
	}

	/**
	 * The nearest work not yet taken of each kind (code design stage 7, A1.5), who can be met here,
	 * and the roads out with their days.
	 */
	private static List<String> can(Tx tx, long cid, World w, int[][] days, int here, List<Person> people) {
		Map<String, Long> bound = WorldSync.bound(tx, cid);
		List<String> out = new ArrayList<>(), kinds = new ArrayList<>();
		for (Map<String, Object> l : Leads.of(Knowledge.party(tx, cid), bound, Leads.DEFAULT_DAYS, 1)) {
			if (Work.takeable(tx, cid, (String) l.get("id")) && !kinds.contains((String) l.get("ends_by"))) {
				kinds.add((String) l.get("ends_by"));
				out.add("take: " + sentence((String) l.get("cause")) + " (" + l.get("id") + ")");
			}
		}
		people.stream().limit(MEET).forEach(p -> out.add("meet: " + p.name));
		out.add("go: "
				+ String.join(", ", Ground.routes(w).stream().filter(r -> r.from() == here || r.to() == here).map(r -> {
					int to = r.from() == here ? r.to() : r.from();
					return w.provinces[to].name + (w.provinces[to].wild() ? ", the deep wild" : "") + " ("
							+ Ref.of(Ref.LOCATION, WorldSync.end(bound, to)) + ") " + Seasons.days(w, here, to)
							+ " days";
				}).toList()));
		return out;
	}

	/** A view's sentence without its full stop, to stand in a line. */
	private static String sentence(String s) {
		return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
	}
}
