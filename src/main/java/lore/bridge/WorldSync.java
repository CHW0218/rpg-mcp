package lore.bridge;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.strategic.model.WorldTuning;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.ground.Route;
import lore.strategic.model.Event;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Terrain;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.campaign.SetupDraft;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.session.GameTime;
import se.hirt.mcp.rpg.world.WorldService;

/**
 * Writes to the engine only what never changes or only grows (code design stage 2, section 5):
 * geography as locations, new places as child locations, events as world events.
 */
final class WorldSync {
	/**
	 * Atlas feet per grid step: the base route of two road days at 24 miles a day (8 hours at the
	 * engine's 3 miles an hour), so road days and map distance roughly agree.
	 */
	static final int MILES_PER_ROAD_DAY = 24, FEET_PER_MILE = 5280,
			FEET_PER_STEP = WorldTuning.ROUTE_DAYS * MILES_PER_ROAD_DAY * FEET_PER_MILE;

	private WorldSync() {
	}

	/**
	 * Regions, places and roads at the season's days; the opening becomes its town or is placed
	 * where it lies.
	 */
	static void setup(Tx tx, long cid, World w, Row opening, Map<String, Object> adventure) {
		Map<String, Long> bound = bound(tx, cid);
		places(tx, cid, w, bound, opening);
		int p = openingProvince(w, adventure);
		if (!bound.containsValue(opening.id()) && p != World.NONE) {
			tx.update("location", opening.id(),
					Map.of("parent_id", end(bound, p), "revision", opening.lng("revision") + 1));
		}
		Seasons.roads(tx, cid, w);
	}

	/** After months have run: ages, new places as locations, events not minor as world events. */
	static void months(Tx tx, long cid, World w, int firstEvent) {
		Binds.ages(tx, cid, w);
		Map<String, Long> bound = bound(tx, cid);
		places(tx, cid, w, bound, null);
		List<Event> events = w.log.events();
		for (int id = firstEvent; id < events.size(); id++) {
			// What is closed, and the band's own deeds (each its engine event), are not the engine's rumours.
			if (!events.get(id).minor() && events.get(id).circle() != Event.Circle.CLOSED
					&& !(events.get(id) instanceof Event.Deed)) {
				event(tx, cid, w, bound, events.get(id), id);
			}
		}
	}

	/**
	 * The region map's input (code design stage 4b, section 4): a point per province at its town or
	 * region, a route per road bound to its connection, and the cell of each rough or deep wild
	 * province. Owners are not drawn: they change.
	 */
	static Map<String, Object> worldMap(Tx tx, long cid, World w, Map<String, Object> adventure) {
		Map<String, Long> bound = bound(tx, cid);
		List<Map<String, Object>> rooms = new ArrayList<>(), connections = new ArrayList<>(),
				features = new ArrayList<>();
		for (Province p : w.provinces) {
			rooms.add(Map.of("key", "p" + p.id, "location_ref", Ref.of(Ref.LOCATION, end(bound, p.id)), "point_ft",
					point(p.x, p.y, 0.5)));
			if (p.terrain != Terrain.PLAINS || p.wild()) {
				features.add(Map.of("key", "land-p" + p.id, "kind",
						p.terrain == Terrain.PLAINS ? "WILDERNESS" : p.terrain.name(), "name",
						p.name + (p.wild() ? " (deep wild)" : ""), "polygon_ft", List.of(point(p.x, p.y, 0),
								point(p.x + 1, p.y, 0), point(p.x + 1, p.y + 1, 0), point(p.x, p.y + 1, 0))));
			}
		}
		for (Route r : Ground.routes(w)) {
			long a = end(bound, r.from()), b = end(bound, r.to());
			long road = tx.queryOne(
					"SELECT id FROM location_connection WHERE campaign_id = ? AND location_a_id = ? AND location_b_id = ?",
					cid, Math.min(a, b), Math.max(a, b)).orElseThrow().id();
			String key = "road-p" + r.from() + "-p" + r.to();
			Province from = w.provinces[r.from()], to = w.provinces[r.to()];
			connections.add(Map.of("key", key, "from", "p" + r.from(), "to", "p" + r.to(), "connection_ref",
					Ref.of(Ref.CONNECTION, road)));
			features.add(Map.of("key", key, "kind", "ROUTE", "graph_ref", key, "path_ft",
					List.of(point(from.x, from.y, 0.5), point(to.x, to.y, 0.5))));
		}
		var m = new LinkedHashMap<String, Object>();
		m.put("rooms", rooms);
		m.put("connections", connections);
		m.put("features", features);
		m.put("geometry", Map.of("bounds_ft", List.of(0, 0, Grid.WIDTH * FEET_PER_STEP, Grid.HEIGHT * FEET_PER_STEP)));
		// The engine's own setup reads the region's latitude (docs/MAP_USAGE.md); it is kept here.
		if (adventure.get("region") instanceof Map<?, ?> region && region.get("latitude") instanceof Number latitude) {
			m.put("atlas", Map.of("origin_latitude", latitude));
		}
		return m;
	}

	/**
	 * Publishing put the deep-wild regions under the map's region; every province region goes there
	 * (code design stage 4b, section 6).
	 */
	static void underMap(Tx tx, long cid, String mapRef) {
		long region = tx.get("map_scene", Ref.id(mapRef, "map")).lng("location_id");
		for (Row r : tx.query("SELECT l.* FROM location l JOIN lore_place p ON p.location_id = l.id "
				+ "WHERE p.campaign_id = ? AND l.kind = 'REGION' AND l.parent_id IS NULL", cid)) {
			tx.update("location", r.id(), Map.of("parent_id", region, "revision", r.lng("revision") + 1));
		}
	}

	/** A grid position in atlas feet; {@code at} 0.5 is the middle of the cell. */
	private static List<Double> point(int x, int y, double at) {
		return List.of((x + at) * FEET_PER_STEP, (y + at) * FEET_PER_STEP);
	}

	/** Named by the opening's parent or region, else by the setup's region; or World.NONE. */
	static int openingProvince(World w, Map<String, Object> adventure) {
		Map<String, Object> spec = SetupDraft.openingLocation(adventure);
		return Stream.of(spec.get("parent"), spec.get("region"), adventure.get("region"))
				.map(named -> provinceNamed(w, String.valueOf(named instanceof Map<?, ?> m ? m.get("name") : named)))
				.filter(p -> p != World.NONE).findFirst().orElse(World.NONE);
	}

	/** A province by its name, which is also its town's, or by its region's name. */
	static int provinceNamed(World w, String name) {
		return Arrays.stream(w.provinces)
				.filter(p -> p.name.equalsIgnoreCase(name) || regionName(p).equalsIgnoreCase(name)).mapToInt(p -> p.id)
				.findFirst().orElse(World.NONE);
	}

	private static String regionName(Province p) {
		return p.wild() ? p.name : "Lands of " + p.name;
	}

	/** Place key to location id. */
	static Map<String, Long> bound(Tx tx, long cid) {
		Map<String, Long> out = new TreeMap<>();
		for (Row r : tx.query("SELECT place_key, location_id FROM lore_place WHERE campaign_id = ?", cid)) {
			out.put(r.str("place_key"), r.lng("location_id"));
		}
		return out;
	}

	/** The province a location lies in, through its lineage, or World.NONE. */
	static int province(Tx tx, long cid, long locationId) {
		for (long id : WorldService.lineage(tx, locationId)) {
			Row r = tx.queryOne("SELECT place_key FROM lore_place WHERE campaign_id = ? AND location_id = ?", cid, id)
					.orElse(null);
			if (r != null) {
				String key = r.str("place_key");
				return Integer.parseInt(key.substring(1, key.contains("/") ? key.indexOf('/') : key.length()));
			}
		}
		return World.NONE;
	}

	private static void places(Tx tx, long cid, World w, Map<String, Long> bound, Row opening) {
		for (Province p : w.provinces) {
			String key = "p" + p.id;
			List<String> tags = tags(p.terrain);
			if (!bound.containsKey(key)) {
				bind(tx, cid, bound, key, WorldService.insertLocation(tx, cid, regionName(p), "REGION",
						p.wild() ? "Deep wild: no realm holds or settles it." : null, null, "SEMANTIC", tags));
			}
			for (Place place : Ground.places(w, p.id)) {
				if (bound.containsKey(place.key())) {
					continue;
				}
				long region = bound.get(key);
				if (place.kind() == PlaceKind.TOWN && opening != null
						&& opening.str("name").equalsIgnoreCase(place.name())) {
					List<Object> merged = new ArrayList<>(opening.list("tags_json"));
					merged.addAll(tags);
					tx.update("location", opening.id(), Map.of("parent_id", region, "tags_json", Json.write(merged),
							"revision", opening.lng("revision") + 1));
					bind(tx, cid, bound, place.key(), opening.id());
				} else if (place.kind() == PlaceKind.TOWN) {
					bind(tx, cid, bound, place.key(), WorldService.insertLocation(tx, cid, place.name(), "SETTLEMENT",
							description(w, place), region, "SEMANTIC", tags));
				} else {
					bind(tx, cid, bound, place.key(), WorldService.insertLocation(tx, cid, place.name(), "SITE",
							description(w, place), region, "SEMANTIC", null));
					// Every place can be walked to from its town (code design stage 4b, section 1).
					WorldService.connect(tx, cid, end(bound, p.id), bound.get(place.key()),
							place.kind() == PlaceKind.FORT ? "STREET" : "PATH", null, Ground.minutesFromTown(w, place),
							null, null);
				}
			}
		}
	}

	/**
	 * The terrain as the engine's travel policy reads it (TravelJourneyService.policy); plains has
	 * none.
	 */
	private static List<String> tags(Terrain t) {
		return switch (t) {
		case PLAINS -> List.of();
		case MOUNTAINS -> List.of("mountain");
		default -> List.of(t.name().toLowerCase());
		};
	}

	/** Facts that do not change: kind, then age and size in the words of PLACE, and making. */
	private static String description(World w, Place place) {
		if (place.cause() == World.NONE) {
			return place.kind().label + " of " + w.provinces[place.province()].name + ".";
		}
		String size = place.kind() == PlaceKind.VAULT ? "" : ", " + Places.strength(place.tier());
		return place.kind().label + " (" + WorldView.Scale.AGE.word(Places.years(w, place)) + size + "), made "
				+ Dates.record(w, w.log.events().get(place.cause()));
	}

	private static void bind(Tx tx, long cid, Map<String, Long> bound, String key, long locationId) {
		tx.insert("lore_place", Map.of("campaign_id", cid, "place_key", key, "location_id", locationId));
		bound.put(key, locationId);
	}

	/** A road ends at the province's town, or at its region where it has none. */
	static long end(Map<String, Long> bound, int province) {
		Long town = bound.get("p" + province + "/town");
		return town != null ? town : bound.get("p" + province);
	}

	/** Not NarrativeService.applyOne: it also appends a ledger event, and only this is written. */
	private static void event(Tx tx, long cid, World w, Map<String, Long> bound, Event e, int id) {
		List<String> regions = new ArrayList<>();
		for (int p : new TreeSet<>(e.namedProvinces())) {
			regions.add(Ref.of(Ref.LOCATION, bound.get("p" + p)));
		}
		long seq = WorldStore.eventMinute(e, id);
		var cols = new LinkedHashMap<String, Object>();
		cols.put("campaign_id", cid);
		cols.put("visibility", "GM_ONLY");
		cols.put("provenance", "MECHANICAL_CONSEQUENCE");
		cols.put("created_at", Instant.now().toString());
		cols.put("game_time", GameTime.render(seq));
		cols.put("game_seq", seq);
		cols.put("title", Dates.record(w, e));
		cols.put("channels_json", Json.write(List.of("RUMOR")));
		cols.put("affected_refs_json", Json.write(regions));
		tx.insert("world_event", cols);
	}

	/** The party's province, or World.NONE. */
	static int here(Tx tx, long cid) {
		Row campaign = tx.get("campaign", cid);
		return campaign.isNull("current_location_id") ? World.NONE
				: province(tx, cid, campaign.lng("current_location_id"));
	}

	/** The place a location ref names; else refused with those of its province or the party's. */
	static Place place(Tx tx, long cid, World w, String ref) {
		Map<String, Long> bound = WorldSync.bound(tx, cid);
		int at = ref != null && ref.matches(Ref.LOCATION + ":\\d+") ? province(tx, cid, w, ref) : here(tx, cid);
		List<Place> places = at == World.NONE ? List.of() : Ground.places(w, at);
		return places.stream().filter(p -> Objects.equals(ref, Ref.ofNullable(Ref.LOCATION, bound.get(p.key()))))
				.findFirst().orElseThrow(() -> Refs.refused("ref", "a place's location:N", ref, places.stream()
						.map(p -> p.name() + " (" + Ref.ofNullable(Ref.LOCATION, bound.get(p.key())) + ")").toList()));
	}

	/** By name or by the ref of a location in it; else refused with the nearest names. */
	static int province(Tx tx, long cid, World w, String ref) {
		if (ref != null && ref.startsWith(Ref.LOCATION + ":")) {
			return require(province(tx, cid, Ref.id(ref, Ref.LOCATION)), "The province of " + ref);
		}
		return Optional.of(provinceNamed(w, ref)).filter(p -> p != World.NONE)
				.orElseThrow(() -> Refs.refused("ref", "a town or province name, or a location:N in it", ref,
						Arrays.stream(w.provinces).map(p -> p.name).toList()));
	}

	static int require(int province, String what) {
		if (province == World.NONE) {
			throw RpgException.notFound(what);
		}
		return province;
	}
}
