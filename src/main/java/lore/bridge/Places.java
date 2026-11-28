package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lore.ground.Band;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.report.ChronicleText;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;

/** What a place holds and what the road holds (code design stage 4, section 4). */
final class Places {
	static final int PLACE_LINES = 10, DWELLER_UNREST = 40, COIN_PER_TIER_SQUARED = 10, WORTH_HALVING_YEARS = 50;
	static final int BAND_TIER = 3, HOST_TIER = 4;
	/**
	 * A journey's hooks: at most this many lines, the events of the last months (code design stage
	 * 4b, section 3).
	 */
	static final int HOOK_LINES = 4, HOOK_MONTHS = 3, HOOK_EVENTS = 2, HOOK_STATE_BAND = 2;

	private Places() {
	}

	/**
	 * PLACE: kind, age and making, what happened there since; dwellers and worth, or who holds it.
	 */
	static Map<String, Object> place(World w, Map<String, Long> bound, Place place, boolean emptied) {
		Province p = w.provinces[place.province()];
		var m = new LinkedHashMap<String, Object>();
		m.put("place", place.name());
		m.put("kind", place.kind().label.toLowerCase());
		Event made = place.cause() == World.NONE ? null : w.log.events().get(place.cause());
		m.put("lines",
				WorldView.lines(w,
						e -> e != made && e.namedProvinces().contains(p.id)
								&& !(e instanceof Event.Deed d && d.site() != World.NONE && d.site() != place.cause()),
						place.since(), PLACE_LINES, false));
		if (made == null) {
			Realm owner = w.realm(p.owner);
			Person ruler = owner == null ? null : w.person(owner.ruler);
			m.put("held_by", owner == null ? "no one" : owner.name);
			m.put("garrison", Ground.bands(w, p.id).stream().filter(b -> b.realm() == p.owner)
					.map(b -> b.size() + " men").toList());
			m.put("troubles", troubles(w, bound, p));
			m.put("houses", ruler != null && owner.capital == p.id && ruler.house != World.NONE
					? List.of(w.houses.get(ruler.house).name()) : List.of());
			return m;
		}
		int years = years(w, place);
		m.put("age", WorldView.Scale.AGE.word(years) + ", " + years + " years");
		m.put("made", Dates.line(w, made));
		m.put("emptied", emptied);
		m.put("dwellers", dwellers(w, p, place));
		if (place.kind() != PlaceKind.VAULT) {
			m.put("strength", strength(place.tier()));
		}
		m.put("worth", worth(w, place, emptied));
		return m;
	}

	/** A location the world made, as PLACE shows it; empty for any other. */
	static Optional<Map<String, Object>> facts(Tx tx, long cid, long locationId) {
		World w = WorldStore.world(tx, cid);
		// A region is bound as p{n}, a place as p{n}/{place}.
		if (w == null || WorldSync.bound(tx, cid).entrySet().stream()
				.noneMatch(e -> e.getValue() == locationId && e.getKey().contains("/"))) {
			return Optional.empty();
		}
		Place place = WorldSync.place(tx, cid, w, Ref.of(Ref.LOCATION, locationId));
		return Optional.of(place(w, WorldSync.bound(tx, cid), place, Deeds.emptied(tx, cid, place)));
	}

	/** ROAD: each province after the party's on the shortest road, with its leg's days. */
	static Map<String, Object> road(World w, Map<String, Long> bound, int[][] days, int from, int to) {
		var m = new LinkedHashMap<String, Object>();
		m.put("to", w.provinces[to].name);
		m.put("days", days[from][to]);
		int at = from;
		List<Map<String, Object>> legs = new ArrayList<>();
		for (int next : Ground.path(w, days, from, to)) {
			Province p = w.provinces[next];
			var leg = new LinkedHashMap<String, Object>();
			leg.put("province", p.name);
			leg.put("days", Ground.leg(w, at, next));
			leg.put("owner", p.owner == World.NONE ? "no one" : w.realm(p.owner).name);
			leg.put("state", WorldView.Scale.PROSPERITY.word(p.prosperity) + ", "
					+ WorldView.Scale.DEVASTATION.word(p.devastation) + ", " + WorldView.Scale.UNREST.word(p.unrest));
			leg.put("bands", bands(w, next));
			leg.put("troubles", troubles(w, bound, p));
			leg.put("lair", p.lair() == null ? null : strength(p.lair().tier()) + " of beasts");
			leg.values().removeIf(v -> v == null);
			legs.add(leg);
			at = next;
		}
		m.put("legs", legs);
		return m;
	}

	/**
	 * Troubles, bands on the move, a siege or lair, a ruined or restless land, then recent local
	 * events.
	 */
	static List<String> hooks(World w, Map<String, Long> bound, int province) {
		Province p = w.provinces[province];
		List<String> out = new ArrayList<>(troubles(w, bound, p));
		out.addAll(Ground.bands(w, province).stream().filter(b -> !b.doing().equals("garrison")).map(b -> band(w, b))
				.toList());
		if (p.siege != null) {
			out.add(siege(w, p));
		}
		if (p.lair() != null) {
			out.add(lair(p));
		}
		// Past the second band of either scale's words.
		if (p.devastation >= WorldView.Scale.DEVASTATION.thresholds[HOOK_STATE_BAND - 1]
				|| p.unrest >= WorldView.Scale.UNREST.thresholds[HOOK_STATE_BAND - 1]) {
			out.add("The land is " + WorldView.Scale.DEVASTATION.word(p.devastation) + "; the people "
					+ WorldView.Scale.UNREST.word(p.unrest) + ".");
		}
		// A trouble's beginning is already its line above.
		out.addAll(WorldView.lines(w, e -> e.namedProvinces().contains(province) && !(e instanceof Event.TroubleBegan),
				w.month - HOOK_MONTHS + 1, HOOK_EVENTS, true));
		return out.subList(0, Math.min(HOOK_LINES, out.size()));
	}

	static List<String> bands(World w, int province) {
		return Ground.bands(w, province).stream().map(b -> band(w, b)).toList();
	}

	static String band(World w, Band b) {
		return WorldView.realmName(w.realm(b.realm())) + ": " + b.size() + " men"
				+ (b.leader().isEmpty() ? "" : " under " + b.leader()) + ", " + b.doing();
	}

	static String siege(World w, Province p) {
		return p.name + " is under siege by " + w.realm(p.siege.besieger).name + ", month " + p.siege.months + ".";
	}

	static String lair(Province p) {
		return "A lair troubles " + p.name + ": " + strength(p.lair().tier()) + " of beasts.";
	}

	/**
	 * The trouble that dens there (code design stage 7, A3), else the first row of the table of
	 * section 4 that applies, a beast trouble's beasts by name and number.
	 */
	static String dwellers(World w, Province p, Place place) {
		for (Trouble t : Troubles.of(p)) {
			if (place.equals(Dens.of(w, p, t).site())) {
				return Dens.of(w, p, t).foes() + ", denning here";
			}
		}
		boolean beasts = has(p, TroubleKind.BEASTS) || p.lair() != null
				|| Arrays.stream(p.neighbors).anyMatch(n -> w.provinces[n].wild());
		if (beasts || has(p, TroubleKind.BANDITS) || p.unrest >= DWELLER_UNREST) {
			return beasts
					? Troubles.of(p).stream().filter(t -> t.kind() == TroubleKind.BEASTS).findFirst()
							.map(t -> Dens.of(w, p, t).foes()).orElse("beasts of the wild") + ", gone to ground in it"
					: "outlaws using it as a camp";
		}
		return switch (place.kind()) {
		case BATTLEFIELD -> "scavengers and the unburied dead";
		case FALLEN_COURT -> "squatters and those who still serve the old house";
		case VAULT -> "no one living: it is sealed and warded";
		default -> "vermin and the desperate";
		};
	}

	static String strength(int tier) {
		return tier >= HOST_TIER ? "a host" : tier == BAND_TIER ? "a band" : "a handful";
	}

	/** The worth in words and gp. */
	static String worth(World w, Place place, boolean emptied) {
		int gp = emptied ? 0 : gp(w, place);
		String word = gp == 0 ? "nothing"
				: place.tier() >= HOST_TIER ? "a hoard" : place.tier() == BAND_TIER ? "a purse" : "scraps";
		return word + ", " + gp + " gp";
	}

	/** 10 x tier squared, halved for each full 50 years of age above 50. */
	static int gp(World w, Place place) {
		return COIN_PER_TIER_SQUARED * place.tier() * place.tier() >> Math.max(0,
				(years(w, place) - WORTH_HALVING_YEARS) / WORTH_HALVING_YEARS);
	}

	/** "{site}: {the event that made it} in the year {n}." */
	static String made(World w, Place place) {
		String made = ChronicleText.of(w, w.log.events().get(place.cause()));
		return place.name() + ": " + made.substring(0, made.length() - 1) + " in "
				+ (place.since() < WorldStore.month(0) ? "the year " + (place.since() / WorldTuning.MONTHS_PER_YEAR + 1)
						: Dates.month(w, place.since()))
				+ ".";
	}

	/** The roads out: each neighbour with its owner and days. */
	static List<String> roads(World w, int id) {
		return Ground.routes(w).stream().filter(r -> r.from() == id || r.to() == id).map(r -> {
			Province n = w.provinces[r.from() == id ? r.to() : r.from()];
			return n.name + " (" + WorldView.ownerName(w, n) + "), " + r.days() + " days";
		}).toList();
	}

	static int years(World w, Place place) {
		return (w.month - place.since()) / WorldTuning.MONTHS_PER_YEAR;
	}

	private static boolean has(Province p, TroubleKind kind) {
		return Troubles.of(p).stream().anyMatch(t -> t.kind() == kind);
	}

	/**
	 * Each trouble as the line of its beginning, how grave it is and its den (code design stage 7,
	 * A3).
	 */
	static List<String> troubles(World w, Map<String, Long> bound, Province p) {
		return Troubles.of(p).stream().map(t -> {
			String began = ChronicleText.of(w, new Event.TroubleBegan(t.since(), p.id, t.kind(), t.severity()));
			Dens.Den den = Dens.of(w, p, t);
			return began.substring(0, began.length() - 1) + " in " + Dates.month(w, t.since()) + " ("
					+ WorldView.Scale.SEVERITY.word(t.severity()) + "): " + den.foes() + ", at " + den.where(w, bound)
					+ (den.holds() == 0 ? "." : ", holding " + den.holds() + " gp.");
		}).toList();
	}
}
