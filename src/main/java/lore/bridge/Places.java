package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;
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
import se.hirt.mcp.rpg.world.WorldService;

/** What a place holds and what the road holds (code design stage 4, section 4). */
final class Places {
	static final int PLACE_LINES = 10, BAND_TIER = 3, HOST_TIER = 4;
	/** A journey's hooks: at most this many lines (code design stage 4b, section 3). */
	static final int HOOK_LINES = 4;
	/**
	 * A way through the deep wild counts as this much longer, so that it is taken only if none else
	 * is.
	 */
	static final int WILD_DAYS = 1000;
	static final String UNSEEN = "the party has not found this out";

	private Places() {
	}

	/**
	 * PLACE: kind, age and making, what happened there since; at the site its nature, who is in it
	 * and what it holds (code design nature, section 3), with what only the game master holds under
	 * {@code unseen}; away from it what is said of it (code design people, section 3). A town: its
	 * nature, its owner and any who hold it against them.
	 */
	static Map<String, Object> place(Tx tx, long cid, World w, Place place) {
		Map<String, Long> bound = WorldSync.bound(tx, cid);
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
			m.put("occupied_by", p.occupied() ? w.realm(p.controller).name : null);
			m.put("garrison", Ground.bands(w, p.id).stream().filter(b -> b.realm() == p.owner)
					.map(b -> b.size() + " men").toList());
			m.put("troubles", troubles(w, bound, p));
			m.put("houses", ruler != null && owner.capital == p.id && ruler.house != World.NONE
					? List.of(w.houses.get(ruler.house).name()) : List.of());
			if (place.kind() == PlaceKind.TOWN) {
				m.put("nature", Nature.of(w, p).view());
			}
			m.values().removeIf(v -> v == null);
			return m;
		}
		int years = years(w, place);
		m.put("age", WorldView.Scale.AGE.word(years) + ": made " + Say.ago(w, place.since()));
		if (!at(tx, cid, place)) {
			m.put("said_of_it", said(w, place));
			return m;
		}
		m.put("made", Dates.line(w, made));
		boolean emptied = Things.emptied(WorldStore.ledger(tx, cid), place);
		m.put("emptied", emptied);
		Holds holds = Holds.of(w, place, emptied);
		m.put("nature", Nature.of(w, place, holds.people(), List.of()).view());
		m.put("in_it", holds.inIt());
		m.put("holds", holds.view());
		if (!holds.rules().isEmpty()) {
			m.put("unseen", Map.of("rules", holds.rules(), "note", UNSEEN));
		}
		return m;
	}

	/**
	 * What is said of a site by those who have not been in (code design people, section 3): its
	 * making, and who last went in.
	 */
	static List<String> said(World w, Place place) {
		List<String> out = new ArrayList<>(List.of(made(w, place)));
		WorldView.lines(w, e -> e instanceof Event.Deed d && d.site() == place.cause(), place.since(), 1, true)
				.forEach(l -> out.add("last gone into: " + l));
		return out;
	}

	/** A province's town, whose notes its places and people show (CODE-DESIGN-POLISH 3). */
	static Optional<Place> town(World w, int province) {
		return province == World.NONE ? Optional.empty()
				: Ground.places(w, province).stream().filter(x -> x.kind() == PlaceKind.TOWN).findFirst();
	}

	/** Whether the party stands at the place or within it. */
	static boolean at(Tx tx, long cid, Place place) {
		Long id = WorldSync.bound(tx, cid).get(place.key());
		return id != null && WorldService.lineage(tx, tx.get("campaign", cid).lng("current_location_id")).contains(id);
	}

	/** A location the world made, as PLACE shows it; empty for any other. */
	static Optional<Map<String, Object>> facts(Tx tx, long cid, long locationId) {
		World w = WorldStore.world(tx, cid);
		// A region is bound as p{n}, a place as p{n}/{place}.
		if (w == null || WorldSync.bound(tx, cid).entrySet().stream()
				.noneMatch(e -> e.getValue() == locationId && e.getKey().contains("/"))) {
			return Optional.empty();
		}
		return Optional.of(place(tx, cid, w, WorldSync.place(tx, cid, w, Ref.of(Ref.LOCATION, locationId))));
	}

	/**
	 * ROAD: each province after the party's on the shortest road by this season's days; a way
	 * through the deep wild only where there is no other, and said (code design people, fault 9).
	 */
	static Map<String, Object> road(World w, Map<String, Long> bound, int from, int to) {
		var m = new LinkedHashMap<String, Object>();
		m.put("to", w.provinces[to].name);
		IntBinaryOperator way = (a, b) -> Seasons.days(w, a, b) + (w.provinces[b].wild() && b != to ? WILD_DAYS : 0);
		int[][] roads = Ground.days(w, way);
		boolean wild = roads[from][to] >= WILD_DAYS;
		m.put("road", Say.road(roads[from][to] % WILD_DAYS));
		m.put("note", wild ? "through the deep wild: there is no other road" : null);
		m.values().removeIf(v -> v == null);
		int at = from;
		List<Map<String, Object>> legs = new ArrayList<>();
		for (int next : Ground.path(w, roads, way, from, to)) {
			Province p = w.provinces[next];
			var leg = new LinkedHashMap<String, Object>();
			leg.put("province", p.name + (p.wild() ? " (deep wild)" : ""));
			leg.put("road", Say.road(Seasons.days(w, at, next)));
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
	 * A journey's lines for a leg, of its end province or else its start (stage 4b, section 3):
	 * only what is on the road stops it (code design people, fault 6): a den or lair, an army, a
	 * site the band has not emptied, travellers fleeing a town taken within the month.
	 */
	static List<String> hooks(Tx tx, long cid, long fromLocationId, long toLocationId) {
		int p = province(tx, cid, toLocationId);
		p = p != World.NONE ? p : province(tx, cid, fromLocationId);
		World w = WorldStore.world(tx, cid);
		return p == World.NONE ? List.of()
				: hooks(w, WorldSync.bound(tx, cid), p, place -> Things.emptied(WorldStore.ledger(tx, cid), place));
	}

	static List<String> hooks(World w, Map<String, Long> bound, int province, Predicate<Place> emptied) {
		Province p = w.provinces[province];
		// A den's place and numbers are its holder's to tell, not the road's (POLISH 3).
		List<String> out = new ArrayList<>(Troubles.of(p).stream().map(t -> began(w, p, t, false)).toList());
		out.addAll(Ground.bands(w, province).stream().filter(b -> !b.doing().equals("garrison")).map(b -> band(w, b))
				.toList());
		if (p.siege != null) {
			out.add(siege(w, p));
		}
		if (p.lair() != null) {
			out.add(lair(p));
		}
		out.addAll(
				WorldView.lines(w, e -> e instanceof Event.SiegeWon x && x.province() == province, w.month - 1, 1, true)
						.stream().map(l -> "People flee the town: " + l).toList());
		Ground.places(w, province).stream()
				.filter(s -> s.cause() != World.NONE && s.kind() != PlaceKind.TOWN && !emptied.test(s))
				.forEach(s -> out.add(made(w, s)));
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
			return n.name + " (" + WorldView.ownerName(w, n) + "), " + Say.road(Seasons.days(w, r.from(), r.to()));
		}).toList();
	}

	static int years(World w, Place place) {
		return (w.month - place.since()) / WorldTuning.MONTHS_PER_YEAR;
	}

	/**
	 * Each trouble as the line of its beginning, how grave it is and its den as people tell it
	 * (code design stage 7, A3; people, section 3).
	 */
	static List<String> troubles(World w, Map<String, Long> bound, Province p) {
		return Troubles.of(p).stream().map(t -> began(w, p, t, true) + ": " + Dens.of(w, p, t).said(w, bound) + ".")
				.toList();
	}

	private static String began(World w, Province p, Trouble t, boolean open) {
		String began = ChronicleText.of(w, new Event.TroubleBegan(t.since(), p.id, t.kind(), t.severity()));
		return began.substring(0, began.length() - 1) + " in " + Dates.month(w, t.since()) + " ("
				+ WorldView.Scale.SEVERITY.word(t.severity()) + ")" + (open ? "" : ".");
	}

	/**
	 * The chronicle's line for a trouble's beginning, or a feud's with the heads of its houses and
	 * what is asked (code design people, section 1).
	 */
	static String began(World w, Province p, Trouble t) {
		String began = ChronicleText.of(w, new Event.TroubleBegan(t.since(), p.id, t.kind(), t.severity()));
		List<String> heads = Locals.set(w, p).stream().filter(l -> l.role() == Locals.Role.HEAD)
				.map(l -> l.name() + ", head of " + l.cause()).toList();
		return t.kind() == TroubleKind.FEUD ? began.substring(0, began.length() - 1) + ", between "
				+ String.join(", and ", heads) + ": to settle it, either way." : began;
	}

	/** The logged beginning of a trouble, or NONE. */
	static int event(World w, Province p, Trouble t) {
		List<Event> log = w.log.events();
		return IntStream
				.iterate(log.size() - 1, i -> i >= 0, i -> i - 1).filter(i -> log.get(i) instanceof Event.TroubleBegan b
						&& b.province() == p.id && b.kind() == t.kind() && b.month() == t.since())
				.findFirst().orElse(World.NONE);
	}

	/** A location's province by its lineage, else where the roads to it lead; NONE if nowhere. */
	static int province(Tx tx, long cid, long location) {
		return province(tx, cid, location, new java.util.HashSet<>());
	}

	private static int province(Tx tx, long cid, long at, java.util.Set<Long> seen) {
		for (long id : seen.add(at) ? WorldService.lineage(tx, at) : List.<Long> of()) {
			int p = tx.queryOne("SELECT place_key FROM lore_place WHERE campaign_id = ? AND location_id = ?", cid, id)
					.map(r -> r.str("place_key").split("/")[0].substring(1)).map(Integer::parseInt).orElse(World.NONE);
			p = p != World.NONE ? p
					: tx.query("SELECT location_a_id AS a, location_b_id AS b FROM location_connection WHERE "
							+ "campaign_id = ? AND (location_a_id = ? OR location_b_id = ?)", cid, id, id).stream()
							.mapToInt(c -> province(tx, cid, c.lng("a") == id ? c.lng("b") : c.lng("a"), seen))
							.filter(x -> x != World.NONE).findFirst().orElse(World.NONE);
			if (p != World.NONE) {
				return p;
			}
		}
		return World.NONE;
	}
}
