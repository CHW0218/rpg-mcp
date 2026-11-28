package lore.bridge;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.ground.Route;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.report.Chronicle;
import se.hirt.mcp.rpg.campaign.SetupDraft;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.GameTime;
import se.hirt.mcp.rpg.world.WorldService;

/**
 * Writes to the engine only what never changes or only grows (code design stage 2, section 5):
 * geography as locations, new places as child locations, events as world events.
 */
final class WorldSync {
	private WorldSync() {
	}

	/** Regions, places and roads; the opening becomes its town or is placed where it lies. */
	static void setup(Tx tx, long cid, World w, Row opening, Map<String, Object> adventure) {
		Map<String, Long> bound = bound(tx, cid);
		places(tx, cid, w, bound, opening);
		int p = openingProvince(w, adventure);
		if (!bound.containsValue(opening.id()) && p != World.NONE) {
			tx.update("location", opening.id(),
					Map.of("parent_id", end(bound, p), "revision", opening.lng("revision") + 1));
		}
		for (Route r : Ground.routes(w)) {
			WorldService.connect(tx, cid, end(bound, r.from()), end(bound, r.to()), "ROAD", null,
					r.days() * GameTime.MINUTES_PER_DAY, null, null);
		}
	}

	/** After months have run: new places as locations, every event not minor as a world event. */
	static void months(Tx tx, long cid, World w, int firstEvent) {
		Map<String, Long> bound = bound(tx, cid);
		places(tx, cid, w, bound, null);
		List<Event> events = w.log.events();
		for (int id = firstEvent; id < events.size(); id++) {
			if (!events.get(id).minor()) {
				event(tx, cid, w, bound, events.get(id), id);
			}
		}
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
			if (!bound.containsKey(key)) {
				bind(tx, cid, bound, key, WorldService.insertLocation(tx, cid, regionName(p), "REGION",
						p.wild() ? "Deep wild: no realm holds or settles it." : null, null, "SEMANTIC", null));
			}
			for (Place place : Ground.places(w, p.id)) {
				if (bound.containsKey(place.key())) {
					continue;
				}
				long region = bound.get(key);
				if (place.kind() == PlaceKind.TOWN && opening != null
						&& opening.str("name").equalsIgnoreCase(place.name())) {
					tx.update("location", opening.id(),
							Map.of("parent_id", region, "revision", opening.lng("revision") + 1));
					bind(tx, cid, bound, place.key(), opening.id());
				} else {
					bind(tx, cid, bound, place.key(),
							WorldService.insertLocation(tx, cid, place.name(),
									place.kind() == PlaceKind.TOWN ? "SETTLEMENT" : "SITE", description(w, place),
									region, "SEMANTIC", null));
				}
			}
		}
	}

	/** Facts that cannot change: kind, a site's tier (not a lair's), and its making. */
	private static String description(World w, Place place) {
		if (place.cause() == World.NONE) {
			return place.kind().label + " of " + w.provinces[place.province()].name + ".";
		}
		String tier = place.kind() == PlaceKind.LAIR ? "" : " of tier " + place.tier();
		return place.kind().label + tier + ", made " + Chronicle.line(w, w.log.events().get(place.cause()));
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
		for (int p : new TreeSet<>(WorldView.named(e).provinces())) {
			regions.add(Ref.of(Ref.LOCATION, bound.get("p" + p)));
		}
		long seq = WorldStore.eventMinute(e.month(), id);
		var cols = new LinkedHashMap<String, Object>();
		cols.put("campaign_id", cid);
		cols.put("visibility", "GM_ONLY");
		cols.put("provenance", "MECHANICAL_CONSEQUENCE");
		cols.put("created_at", Instant.now().toString());
		cols.put("game_time", GameTime.render(seq));
		cols.put("game_seq", seq);
		cols.put("title", Chronicle.line(w, e));
		cols.put("channels_json", Json.write(List.of("RUMOR")));
		cols.put("affected_refs_json", Json.write(regions));
		tx.insert("world_event", cols);
	}
}
