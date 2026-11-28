package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Site;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Relations;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import lore.strategic.people.Pretenders;
import lore.strategic.report.ChronicleText;
import lore.strategic.war.WarEffort;
import lore.strategic.war.WarTuning;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;

/**
 * Work the world offers near the party, computed from the state (code design stage 3, section 2).
 */
record Leads(World w, Map<String, Long> bound, int[][] days, int here, Map<Integer, Integer> standing, List<Lead> out,
		Knowledge known, Map<Ledger.Key, List<Ledger.Entry>> facts) {
	static final int DEFAULT_DAYS = 12, MAX_LEADS = 20, MAX_DELVES = 4, MAX_OF_A_KIND = 5;
	/** Code design stage 7, A4: the bounties fit the wage table, a town pays half. */
	static final int LAIR_PAYER_TREASURY = 90, LAIR_COIN_PER_TIER = 60, RISING_UNREST = 50;
	static final int BANDITS_BOUNTY = 50, BEASTS_BOUNTY = 40, FEUD_BOUNTY = 30, PAYER_TREASURY_PER_BOUNTY = 3,
			TOWN_SHARE = 2;
	static final int ESCORT_PROSPERITY = 5, ESCORT_WAGE = 2, WATCH_UNREST = 30, WATCH_WAGE = 1;
	static final String BOUNTY = "bounty in gp", WAGE = "gp per day",
			LAIR_TERMS = BOUNTY + ", " + LAIR_COIN_PER_TIER + " for each time it is beaten back";
	private static final Set<PlaceKind> DELVE = EnumSet.of(PlaceKind.RUIN, PlaceKind.VAULT, PlaceKind.FALLEN_COURT,
			PlaceKind.BATTLEFIELD);

	enum Kind {
		LAIR, TROUBLE, ESCORT, WATCH, HIRE, SIEGE, CIVIL_WAR, UNREST, COURT, DELVE, WILD
	}

	private record Lead(int days, Kind kind, Map<String, Object> view) {
	}

	/**
	 * A lead's id: its kind, its province and what it is about, e.g. {@code trouble:p12:BANDITS}
	 * (code design stage 5a, section 2).
	 */
	record Id(Kind kind, int province, String about) {
		static Id parse(String id) {
			String[] parts = id == null ? new String[0] : id.split(":");
			try {
				return new Id(Kind.valueOf(parts[0].toUpperCase()), Integer.parseInt(parts[1].substring(1)),
						parts.length > 2 ? parts[2] : null);
			} catch (RuntimeException e) {
				throw RpgException
						.invalidArgument("lead must be an id from world:VIEW leads, e.g. trouble:p12:BANDITS.");
			}
		}

		@Override
		public String toString() {
			return kind.name().toLowerCase() + ":p" + province + (about == null ? "" : ":" + about);
		}
	}

	/** The lead the party can see with that id, at any distance. */
	static Map<String, Object> find(Knowledge k, Map<String, Long> bound, List<Deeds.Deed> deeds, String id) {
		List<Map<String, Object>> leads = of(k, bound, Integer.MAX_VALUE, deeds);
		return leads.stream().filter(l -> l.get("id").equals(id)).findFirst().orElseThrow(() -> Refs.refused("lead",
				"an id from world:VIEW leads", id, leads.stream().map(l -> (String) l.get("id")).toList()));
	}

	/**
	 * The leads within {@code range} road days of the party whose trouble, siege, lair or site has
	 * reached it (code design stage 8, section 6), nearest first, at most 20.
	 */
	static List<Map<String, Object>> of(Knowledge k, Map<String, Long> bound, int range, List<Deeds.Deed> deeds) {
		World w = k.w();
		int[][] days = k.days();
		int here = k.place();
		Leads leads = new Leads(w, bound, days, here, Knowledge.regard(Knowledge.learned(k)), new ArrayList<>(), k,
				k.facts());
		List<Integer> emptied = deeds.stream().filter(d -> d.kind() == Deeds.Kind.EMPTY_SITE).map(Deeds.Deed::target)
				.toList();
		for (Province p : w.provinces) {
			if (days[here][p.id] <= range) {
				leads.province(p, emptied);
			}
		}
		for (Realm r : w.living()) {
			if (r.kind.landed() && r.capital != World.NONE && days[here][r.capital] <= range) {
				leads.realm(r);
			}
		}
		leads.town(range);
		List<Lead> sorted = leads.out.stream().sorted(Comparator.comparingInt(Lead::days).thenComparing(Lead::kind))
				.toList();
		Map<Kind, Integer> taken = new EnumMap<>(Kind.class);
		List<Map<String, Object>> out = new ArrayList<>();
		for (Lead l : sorted) {
			int cap = l.kind() == Kind.DELVE ? MAX_DELVES : MAX_OF_A_KIND;
			if (out.size() < MAX_LEADS && taken.merge(l.kind(), 1, Integer::sum) <= cap) {
				l.view().values().removeIf(v -> v == null);
				out.add(l.view());
			}
		}
		return out;
	}

	static int bounty(Trouble t) {
		return switch (t.kind()) {
		case BANDITS -> BANDITS_BOUNTY;
		case BEASTS -> BEASTS_BOUNTY;
		case FEUD -> FEUD_BOUNTY;
		} * t.severity();
	}

	/**
	 * The province's owner if its treasury holds {@code treasury}, else null: a lair goes unpaid, a
	 * trouble is paid by the town at a third.
	 */
	static Realm payer(World w, Province p, int treasury) {
		Realm owner = w.realm(p.owner);
		return owner != null && owner.treasury >= treasury ? owner : null;
	}

	private void province(Province p, List<Integer> emptied) {
		Site lair = p.lair();
		if (lair != null && reached(p, lair.causeEvent())) {
			Realm payer = payer(w, p, LAIR_PAYER_TREASURY);
			speakTo(pay(
					add(Kind.LAIR, p.id, bound.get("p" + p.id + "/site" + lair.causeEvent()),
							payer == null ? World.NONE : payer.id, Places.lair(p)),
					payer == null ? null : LAIR_COIN_PER_TIER * lair.tier(), LAIR_TERMS), p);
		}
		for (Trouble t : Troubles.of(p)) {
			if (!reached(p, new Ledger.Key(Ledger.Fact.TROUBLE, p.id, t.kind().ordinal()))) {
				continue;
			}
			Realm payer = payer(w, p, PAYER_TREASURY_PER_BOUNTY * bounty(t));
			String began = ChronicleText.of(w, new Event.TroubleBegan(t.since(), p.id, t.kind(), t.severity()));
			Map<String, Object> m = add(Kind.TROUBLE, p.id, WorldSync.end(bound, p.id),
					payer == null ? World.NONE : payer.id, t.kind() == TroubleKind.FEUD
							? began.substring(0, began.length() - 1) + ": to settle it, either way." : began);
			m.putIfAbsent("who", "the town of " + p.name);
			m.put("id", m.get("id") + ":" + t.kind().name());
			m.put("den", Dens.of(w, p, t).view(w, bound));
			speakTo(pay(m, payer == null ? bounty(t) / TOWN_SHARE : bounty(t), BOUNTY), p);
		}
		if (p.siege != null && reached(p, new Ledger.Key(Ledger.Fact.SIEGE, p.id, 0))) {
			add(Kind.SIEGE, p.id, WorldSync.end(bound, p.id), p.owner, Places.siege(w, p));
		}
		Realm holder = w.realm(p.controller);
		boolean rebels = holder != null && holder.kind == RealmKind.REBELS;
		if (rebels || (p.unrest >= RISING_UNREST && Troubles.of(p).isEmpty())) {
			add(Kind.UNREST, p.id, WorldSync.end(bound, p.id), World.NONE,
					rebels ? "Rebels hold " + p.name + "." : p.name + " is close to rising.");
		}
		for (Place place : Ground.places(w, p.id)) {
			if (DELVE.contains(place.kind()) && !emptied.contains(place.cause()) && reached(p, place.cause())) {
				add(Kind.DELVE, p.id, bound.get(place.key()), World.NONE, Places.made(w, place)).put("holds",
						Holds.of(w, place, false).view());
				out.getLast().view().put("id", "delve:p" + p.id + ":e" + place.cause());
			}
		}
		if (p.wild() && Arrays.stream(w.provinces[here].neighbors).anyMatch(n -> n == p.id)) {
			add(Kind.WILD, p.id, WorldSync.end(bound, p.id), World.NONE, p.name + ": no lord, no road.");
		}
	}

	/** The value of a fact as {@code facts} hold it, or NONE. */
	private static int value(Map<Ledger.Key, List<Ledger.Entry>> facts, Ledger.Key key) {
		List<Ledger.Entry> known = facts.get(key);
		return known == null ? World.NONE : known.getLast().value();
	}

	/** The party's own province is seen; elsewhere the fact must have reached it. */
	private boolean reached(Province p, Ledger.Key fact) {
		return p.id == here || value(facts, fact) != World.NONE;
	}

	private boolean reached(Province p, int event) {
		return p.id == here || known.has(event);
	}

	private void realm(Realm r) {
		long capital = WorldSync.end(bound, r.capital);
		int enemy = r.treasury >= WarTuning.HIRE_COST ? WarEffort.outmatchedBy(w, r) : World.NONE;
		if (enemy != World.NONE) {
			pay(add(Kind.HIRE, r.capital, capital, r.id, r.name + " is hiring against " + w.realm(enemy).name + "."),
					WarTuning.HIRE_COST, BOUNTY);
		}
		if (r.pretenderOf != World.NONE && Pretenders.civilWar(w, r) != null) {
			List<String> held = Arrays.stream(w.provinces).filter(p -> p.owner == r.id).map(p -> p.name).toList();
			add(Kind.CIVIL_WAR, r.capital, capital, World.NONE, w.person(r.ruler).name + " holds "
					+ String.join(", ", held) + " against " + w.person(w.realm(r.pretenderOf).ruler).name + ".");
		}
		List<String> why = new ArrayList<>();
		if (Realms.wasUneasy(r)) {
			why.add("its legitimacy is " + WorldView.Scale.LEGITIMACY.of(r.legitimacy));
		}
		if (r.regency) {
			why.add("a regent rules for " + w.person(r.ruler).name);
		}
		if (!why.isEmpty()) {
			add(Kind.COURT, r.capital, capital, r.id,
					"The court of " + r.name + " is uneasy: " + String.join(" and ", why) + ".");
		}
	}

	/**
	 * Work in and from the party's town: escorts to a neighbouring town where bandits or beasts
	 * stand, and the watch where the town is uneasy, troubled or at war.
	 */
	private void town(int range) {
		Province t = w.provinces[here];
		if (t.wild()) {
			return;
		}
		for (int n : t.neighbors) {
			Province to = w.provinces[n];
			boolean danger = Stream.of(t, to).flatMap(p -> Troubles.of(p).stream())
					.anyMatch(x -> x.kind() != TroubleKind.FEUD);
			if (!to.wild() && days[here][n] <= range && danger
					&& Math.min(t.prosperity, to.prosperity) >= ESCORT_PROSPERITY) {
				pay(add(Kind.ESCORT, n, WorldSync.end(bound, n), World.NONE,
						"Merchants of " + t.name + " seek guards for the road to " + to.name + "."), ESCORT_WAGE, WAGE)
						.put("who", "merchants of " + t.name);
				out.getLast().view().put("id", "escort:p" + n + ":p" + here);
			}
		}
		Realm owner = w.realm(t.owner);
		if (owner != null && (t.unrest >= WATCH_UNREST || !Troubles.of(t).isEmpty() || Relations.inWar(w, owner.id))) {
			pay(add(Kind.WATCH, here, WorldSync.end(bound, here), owner.id,
					"The watch of " + t.name + " takes on men, paid by the week."), WATCH_WAGE, WAGE);
		}
	}

	/** Who to speak to about a bounty: the town's reeve, or steward in a capital (stage 7, A4). */
	private void speakTo(Map<String, Object> lead, Province p) {
		if (!p.wild()) {
			Locals.Local reeve = Locals.of(w, p.id, Locals.Role.REEVE.name());
			lead.put("speak_to", reeve.byname(w) + ", " + reeve.office(w));
		}
	}

	private static Map<String, Object> pay(Map<String, Object> lead, Integer coin, String terms) {
		lead.put("pay", coin);
		lead.put("terms", coin == null ? null : terms);
		return lead;
	}

	/** {@code who} offers the work, or is NONE; its standing is shown unless it is besieged. */
	private Map<String, Object> add(Kind kind, int province, Long place, int who, String what) {
		var m = new LinkedHashMap<String, Object>();
		m.put("id", new Id(kind, province, null).toString());
		m.put("kind", kind.name().toLowerCase());
		m.put("where", w.provinces[province].name);
		m.put("place", Ref.ofNullable(Ref.LOCATION, place));
		m.put("days", days[here][province]);
		m.put("who", who == World.NONE ? null : w.realm(who).name);
		m.put("what", what);
		m.put("standing", who == World.NONE || kind == Kind.SIEGE ? null : standing.getOrDefault(who, 0));
		out.add(new Lead(days[here][province], kind, m));
		return m;
	}
}
