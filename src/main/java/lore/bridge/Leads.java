package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Site;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.people.Legitimacy;
import lore.strategic.people.Pretenders;
import lore.strategic.report.ChronicleText;
import lore.strategic.war.WarEffort;
import lore.strategic.war.WarTuning;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * Work the world offers near the party, computed from the state (code design stage 3, section 2).
 */
record Leads(World w, Map<String, Long> bound, int[][] days, int here, Map<Integer, Integer> standing, List<Lead> out) {
	static final int DEFAULT_DAYS = 12, MAX_LEADS = 20, MAX_DELVES = 4;
	static final int LAIR_PAYER_TREASURY = 60, LAIR_COIN_PER_TIER = 30, RISING_UNREST = 50;
	private static final Set<PlaceKind> DELVE = EnumSet.of(PlaceKind.RUIN, PlaceKind.VAULT, PlaceKind.FALLEN_COURT,
			PlaceKind.BATTLEFIELD);

	enum Kind {
		LAIR, HIRE, SIEGE, CIVIL_WAR, UNREST, COURT, DELVE, WILD
	}

	private record Lead(int days, Kind kind, Map<String, Object> view) {
	}

	/** The leads within {@code range} road days of the party, nearest first, at most 20. */
	static List<Map<String, Object>> of(
		World w, Map<String, Long> bound, int[][] days, int here, int range, List<Deeds.Deed> deeds) {
		Leads leads = new Leads(w, bound, days, here, Deeds.standing(deeds), new ArrayList<>());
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
		List<Lead> sorted = leads.out.stream().sorted(Comparator.comparingInt(Lead::days).thenComparing(Lead::kind))
				.toList();
		List<Lead> delves = sorted.stream().filter(l -> l.kind() == Kind.DELVE).skip(MAX_DELVES).toList();
		return sorted.stream().filter(l -> !delves.contains(l)).limit(MAX_LEADS).map(Lead::view).toList();
	}

	private void province(Province p, List<Integer> emptied) {
		Realm owner = w.realm(p.owner);
		Site lair = p.lair();
		if (lair != null) {
			boolean pays = owner != null && owner.treasury >= LAIR_PAYER_TREASURY;
			add(Kind.LAIR, p.id, bound.get("p" + p.id + "/site" + lair.causeEvent()), pays ? owner.id : World.NONE,
					"A lair of tier " + lair.tier() + " troubles " + p.name + ".",
					pays ? LAIR_COIN_PER_TIER * lair.tier() : null);
		}
		if (p.siege != null) {
			add(Kind.SIEGE, p.id, WorldSync.end(bound, p.id), p.owner,
					w.realm(p.siege.besieger).name + " besieges " + p.name + ", month " + p.siege.months + ".", null);
		}
		Realm holder = w.realm(p.controller);
		boolean rebels = holder != null && holder.kind == RealmKind.REBELS;
		if (rebels || p.unrest >= RISING_UNREST) {
			add(Kind.UNREST, p.id, WorldSync.end(bound, p.id), World.NONE,
					rebels ? "Rebels hold " + p.name + "." : p.name + " is close to rising.", null);
		}
		for (Place place : Ground.places(w, p.id)) {
			if (DELVE.contains(place.kind()) && !emptied.contains(place.cause())) {
				String made = ChronicleText.of(w, w.log.events().get(place.cause()));
				add(Kind.DELVE, p.id, bound.get(place.key()), World.NONE,
						place.name() + ": " + made.substring(0, made.length() - 1) + " in the year "
								+ (place.since() / WorldTuning.MONTHS_PER_YEAR + 1) + ".",
						place.tier());
			}
		}
		if (p.wild() && Arrays.stream(w.provinces[here].neighbors).anyMatch(n -> n == p.id)) {
			add(Kind.WILD, p.id, WorldSync.end(bound, p.id), World.NONE, p.name + ": no lord, no road.", null);
		}
	}

	private void realm(Realm r) {
		long capital = WorldSync.end(bound, r.capital);
		int enemy = r.treasury >= WarTuning.HIRE_COST ? WarEffort.outmatchedBy(w, r) : World.NONE;
		if (enemy != World.NONE) {
			add(Kind.HIRE, r.capital, capital, r.id, r.name + " is hiring against " + w.realm(enemy).name + ".",
					WarTuning.HIRE_COST);
		}
		if (r.pretenderOf != World.NONE && Pretenders.civilWar(w, r) != null) {
			List<String> held = Arrays.stream(w.provinces).filter(p -> p.owner == r.id).map(p -> p.name).toList();
			add(Kind.CIVIL_WAR, r.capital, capital, World.NONE, w.person(r.ruler).name + " holds "
					+ String.join(", ", held) + " against " + w.person(w.realm(r.pretenderOf).ruler).name + ".", null);
		}
		List<String> why = new ArrayList<>();
		if (Legitimacy.wasUneasy(r)) {
			why.add("its legitimacy is " + WorldView.Scale.LEGITIMACY.of(r.legitimacy));
		}
		if (r.regency) {
			why.add("a regent rules for " + w.person(r.ruler).name);
		}
		if (!why.isEmpty()) {
			add(Kind.COURT, r.capital, capital, r.id,
					"The court of " + r.name + " is uneasy: " + String.join(" and ", why) + ".", null);
		}
	}

	/** {@code who} offers the work, or is NONE; its standing is shown unless it is besieged. */
	private void add(Kind kind, int province, Long place, int who, String what, Integer stake) {
		var m = new LinkedHashMap<String, Object>();
		m.put("kind", kind.name().toLowerCase());
		m.put("where", w.provinces[province].name);
		m.put("place", Ref.ofNullable(Ref.LOCATION, place));
		m.put("days", days[here][province]);
		m.put("who", who == World.NONE ? null : w.realm(who).name);
		m.put("what", what);
		m.put("stake", stake);
		m.put("standing", who == World.NONE || kind == Kind.SIEGE ? null : standing.getOrDefault(who, 0));
		m.values().removeIf(v -> v == null);
		out.add(new Lead(days[here][province], kind, m));
	}
}
