package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.campaign.SetupDraft;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.protocol.Violation;

/**
 * Things of the world bound to their engine counterparts (code design stage 5a, section 1): a lead
 * to its quest, a person to a character, a realm to a faction.
 */
final class Binds {
	/**
	 * WORK: work promised, to its quest; LOCAL: a local person met, by office, town and since when
	 * (code design stage 6, section 2); FOE: one of a den's foes, by the den's key and number.
	 */
	enum Kind {
		WORK, PERSON, REALM, LOCAL, FOE
	}

	/** {@code state} is a person's office or a realm's line. */
	record Bind(long id, Kind kind, String engineRef, String worldRef, String state, long revision) {
	}

	private static final List<String> WORLDS_OWN = List.of("factions", "world_events", "locations", "world_map");

	private Binds() {
	}

	static List<Bind> all(Tx tx, long cid, Kind kind) {
		return tx.query("SELECT * FROM lore_bind WHERE campaign_id = ? AND kind = ? ORDER BY id", cid, kind.name())
				.stream().map(Binds::of).toList();
	}

	/** The world keys of the people the band has met. */
	static Set<String> met(Tx tx, long cid) {
		return Stream.of(Kind.LOCAL, Kind.PERSON).flatMap(k -> all(tx, cid, k).stream()).map(Bind::worldRef)
				.collect(Collectors.toCollection(TreeSet::new));
	}

	/** The bind of an engine thing, or null. */
	static Bind byEngine(Tx tx, long cid, String engineRef) {
		return tx.queryOne("SELECT * FROM lore_bind WHERE campaign_id = ? AND engine_ref = ?", cid, engineRef)
				.map(Binds::of).orElse(null);
	}

	static long insert(Tx tx, long cid, Kind kind, String engineRef, String worldRef, String state) {
		return tx.insert("lore_bind", Map.of("campaign_id", cid, "kind", kind.name(), "world_ref", worldRef, "state",
				state, "engine_ref", engineRef));
	}

	/** The bind of a thing of the world, or null. */
	static Bind of(Tx tx, long cid, String worldRef) {
		return tx.queryOne("SELECT * FROM lore_bind WHERE campaign_id = ? AND world_ref = ? ORDER BY id DESC LIMIT 1",
				cid, worldRef).map(Binds::of).orElse(null);
	}

	static void state(Tx tx, Bind b, String state) {
		tx.update("lore_bind", b.id, Map.of("state", state, "revision", b.revision + 1));
	}

	/**
	 * A met person's age is the world's, which reckons it from their birth and the clock (one
	 * source per fact): the engine character made at meeting follows it while the world shows them.
	 */
	static void ages(Tx tx, long cid, World w) {
		for (Bind b : Stream.concat(all(tx, cid, Kind.PERSON).stream(), all(tx, cid, Kind.LOCAL).stream()).toList()) {
			String[] ref = b.worldRef.split(":");
			Integer age = b.kind == Kind.PERSON ? Integer.valueOf(w.person(Integer.parseInt(ref[1])).age(w.month))
					: Locals.set(w, w.provinces[Integer.parseInt(ref[1].substring(1))]).stream()
							.filter(l -> l.worldRef().equals(b.worldRef)).findFirst().map(Locals.Local::age)
							.orElse(null);
			Row c = tx.get("character", Ref.id(b.engineRef, Ref.CHARACTER));
			if (age != null && !"DEAD".equals(c.str("life_state")) && !age.equals(c.integer("age"))) {
				tx.update("character", c.id(), Map.of("age", age, "revision", c.lng("revision") + 1));
			}
		}
	}

	/**
	 * The world decides factions, events and places in a campaign whose world was generated before
	 * commit: the bridge bound its realms to factions then (code design stage 5a, section 6).
	 */
	static boolean decides(Tx tx, long cid) {
		return tx.count("SELECT COUNT(*) FROM lore_bind WHERE campaign_id = ? AND kind = 'REALM'", cid) > 0;
	}

	/**
	 * Engine facts with no world counterpart (code design stage 5a, section 8): a completed bound
	 * quest whose work is not done, an unbound quest titled as a lead, a character named as a
	 * person of the world but unbound, a region or town the world did not make.
	 */
	static List<String> audit(Tx tx, long cid, World w, int here) {
		List<String> out = new ArrayList<>();
		Set<String> bound = new TreeSet<>();
		for (Kind kind : Kind.values()) {
			for (Bind b : all(tx, cid, kind)) {
				bound.add(String.valueOf(b.engineRef));
				Row q = kind == Kind.WORK ? tx.get("quest", Ref.id(b.engineRef, "quest")) : null;
				if (q != null && q.str("status").equals("COMPLETED") && Promises.of(tx, cid).stream()
						.anyMatch(x -> x.quest().equals(b.engineRef) && x.doneAt() == World.NONE)) {
					out.add(b.engineRef + " is completed but its work on " + b.worldRef + " is not done.");
				}
			}
		}
		List<Map<String, Object>> leads = here == World.NONE ? List.of()
				: Leads.of(Knowledge.party(tx, cid), WorldSync.bound(tx, cid), Integer.MAX_VALUE, 1, met(tx, cid));
		for (Row q : tx.query("SELECT id, title FROM quest WHERE campaign_id = ? ORDER BY id", cid)) {
			leads.stream().filter(l -> q.str("title").equalsIgnoreCase((String) l.get("cause")))
					.filter(l -> !bound.contains(Ref.of("quest", q.id()))).forEach(l -> out.add(
							Ref.of("quest", q.id()) + " is titled as lead " + l.get("id") + " but not bound to it."));
		}
		Set<String> persons = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		w.persons.forEach(p -> persons.add(p.name));
		for (Row c : tx.query("SELECT id, name FROM character WHERE campaign_id = ? ORDER BY id", cid)) {
			if (persons.contains(c.str("name")) && !bound.contains(Ref.of(Ref.CHARACTER, c.id()))) {
				out.add(Ref.of(Ref.CHARACTER, c.id()) + " is named as a person of the world but not met.");
			}
		}
		for (Row l : tx.query("SELECT id, name, kind FROM location WHERE campaign_id = ? AND kind IN "
				+ "('REGION', 'SETTLEMENT') AND id NOT IN (SELECT location_id FROM lore_place WHERE campaign_id = ?) "
				+ "AND id NOT IN (SELECT location_id FROM map_scene WHERE campaign_id = ? AND location_id IS NOT NULL) "
				+ "ORDER BY id", cid, cid, cid)) {
			out.add(Ref.of(Ref.LOCATION, l.id()) + " " + l.str("name") + " is a " + l.str("kind").toLowerCase()
					+ " the world did not make.");
		}
		return out;
	}

	static void refuse(Tx tx, long cid, String narrativeKind, String locationKind, String characterName) {
		if (!decides(tx, cid)) {
			return;
		}
		if ("FACTION_STATE".equals(narrativeKind) || "WORLD_EVENT".equals(narrativeKind)) {
			throw RpgException.notAllowed("The world decides this: see world:VIEW.");
		}
		if ("REGION".equals(locationKind) || "SETTLEMENT".equals(locationKind)) {
			throw RpgException.notAllowed("Regions and towns are the world's (world:VIEW province lists them); add "
					+ "districts, buildings, areas and sites inside them.");
		}
		if (characterName != null && WorldStore.world(tx, cid).persons.stream()
				.anyMatch(p -> p.alive && p.name.equalsIgnoreCase(characterName))) {
			throw RpgException.notAllowed(characterName + " is a person of the world: world:ACT {deed: meet, to: \""
					+ characterName + "\"} makes the character.");
		}
	}

	/**
	 * Once a world exists, the opening must be one of its towns or name where it lies, and the
	 * world's factions, events, places and map are its own (code design stage 5a, section 6).
	 */
	static List<Violation> setupViolations(World w, Map<String, Object> adventure) {
		String opening = SetupDraft.openingLocationName(adventure);
		boolean placed = w == null
				|| Arrays.stream(w.provinces).anyMatch(p -> !p.wild() && p.name.equalsIgnoreCase(opening))
				|| WorldSync.openingProvince(w, adventure) != World.NONE;
		List<Violation> out = new ArrayList<>(placed ? List.of() : List.of(new Violation("adventure.opening_location",
				"WORLD_PLACE",
				"The opening location must lie in the world: call world:GENERATE, pick one of its starting towns, and set "
						+ "adventure.opening_location to that town or adventure.region to it.")));
		if (w != null) {
			out.addAll(worldsOwn(adventure));
		}
		return out;
	}

	/** Setup sections the world supplies in a campaign generated before commit (section 6). */
	static List<Violation> worldsOwn(Map<String, Object> adventure) {
		return WORLDS_OWN.stream().filter(key -> adventure.get(key) != null)
				.map(key -> new Violation("adventure." + key, "WORLD_DECIDES",
						"The world supplies " + key.replace('_', ' ')
								+ ": its realms become the factions, its events the world events, its "
								+ "provinces and places the locations and its map the region map. Remove adventure."
								+ key + " (see world:VIEW)."))
				.toList();
	}

	private static Bind of(Row r) {
		return new Bind(r.id(), Kind.valueOf(r.str("kind")), r.str("engine_ref"), r.str("world_ref"), r.str("state"),
				r.lng("revision"));
	}
}
