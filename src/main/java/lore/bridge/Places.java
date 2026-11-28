package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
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
	static final int PLACE_LINES = 10, BAND_TIER = 3, HOST_TIER = 4;
	/**
	 * A journey's hooks: at most this many lines, the events of the last months (code design stage
	 * 4b, section 3).
	 */
	static final int HOOK_LINES = 4, HOOK_MONTHS = 3, HOOK_EVENTS = 2, HOOK_STATE_BAND = 2;

	private Places() {
	}

	/**
	 * PLACE: kind, age and making, what happened there since; its nature, who is in it and what it
	 * holds (code design nature, section 3), or a town's nature and who holds it.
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
			if (place.kind() == PlaceKind.TOWN) {
				m.put("nature", Nature.of(w, p).view());
			}
			return m;
		}
		int years = years(w, place);
		m.put("age", WorldView.Scale.AGE.word(years) + ", " + years + " years");
		m.put("made", Dates.line(w, made));
		m.put("emptied", emptied);
		Holds holds = Holds.of(w, place, emptied);
		m.put("nature", Nature.of(w, place, holds.people(), holds.rules()).view());
		m.put("in_it", holds.inIt());
		m.put("holds", holds.view());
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

	/**
	 * ROAD: each province after the party's on the shortest road, with its leg's days this season.
	 */
	static Map<String, Object> road(World w, Map<String, Long> bound, int[][] days, int from, int to) {
		var m = new LinkedHashMap<String, Object>();
		m.put("to", w.provinces[to].name);
		int[][] roads = Seasons.roads(w, days);
		m.put("days", roads[from][to]);
		int at = from;
		List<Map<String, Object>> legs = new ArrayList<>();
		for (int next : Ground.path(w, roads, (a, b) -> Seasons.days(w, a, b), from, to)) {
			Province p = w.provinces[next];
			var leg = new LinkedHashMap<String, Object>();
			leg.put("province", p.name);
			leg.put("days", Seasons.days(w, at, next));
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

	static String strength(int tier) {
		return tier >= HOST_TIER ? "a host" : tier == BAND_TIER ? "a band" : "a handful";
	}

	/** "{site}: {the event that made it} in the year {n}." */
	static String made(World w, Place place) {
		String made = ChronicleText.of(w, w.log.events().get(place.cause()));
		return place.name() + ": " + made.substring(0, made.length() - 1) + " in "
				+ (place.since() < WorldStore.month(0) ? "the year " + (place.since() / WorldTuning.MONTHS_PER_YEAR + 1)
						: Dates.month(w, place.since()))
				+ ".";
	}

	/** The roads out: each neighbour with its owner and days this season. */
	static List<String> roads(World w, int id) {
		return Ground.routes(w).stream().filter(r -> r.from() == id || r.to() == id).map(r -> {
			Province n = w.provinces[r.from() == id ? r.to() : r.from()];
			return n.name + " (" + WorldView.ownerName(w, n) + "), " + Seasons.days(w, r.from(), r.to()) + " days";
		}).toList();
	}

	static int years(World w, Place place) {
		return (w.month - place.since()) / WorldTuning.MONTHS_PER_YEAR;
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

	/** The chronicle's line for a trouble's beginning, or a feud's with what is asked. */
	static String began(World w, Province p, Trouble t) {
		String began = ChronicleText.of(w, new Event.TroubleBegan(t.since(), p.id, t.kind(), t.severity()));
		return t.kind() == TroubleKind.FEUD ? began.substring(0, began.length() - 1) + ": to settle it, either way."
				: began;
	}

	/** The logged beginning of a trouble, or NONE. */
	static int event(World w, Province p, Trouble t) {
		List<Event> log = w.log.events();
		return IntStream
				.iterate(log.size() - 1, i -> i >= 0, i -> i - 1).filter(i -> log.get(i) instanceof Event.TroubleBegan b
						&& b.province() == p.id && b.kind() == t.kind() && b.month() == t.since())
				.findFirst().orElse(World.NONE);
	}
}
