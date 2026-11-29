package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.campaign.SetupDraft;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.protocol.Violation;

/**
 * Things of the world bound to their engine counterparts (code design stage 5a, section 1): a lead
 * to its quest, a person to a character, a realm to a faction.
 */
final class Binds {
	/**
	 * LOCAL: a local person met, by office, town and since when (code design stage 6, section 2).
	 */
	enum Kind {
		WORK, PERSON, REALM, LOCAL
	}

	/** {@code engineRef} is null for work done unasked; {@code state} is the kind's own. */
	record Bind(long id, Kind kind, String engineRef, String worldRef, String state, long revision) {
	}

	private static final List<String> WORLDS_OWN = List.of("factions", "world_events", "locations", "world_map");

	private Binds() {
	}

	static List<Bind> all(Tx tx, long cid, Kind kind) {
		return tx.query("SELECT * FROM lore_bind WHERE campaign_id = ? AND kind = ? ORDER BY id", cid, kind.name())
				.stream().map(Binds::of).toList();
	}

	static Bind byId(Tx tx, long id) {
		return of(tx.get("lore_bind", id));
	}

	/** The bind of an engine thing, or null. */
	static Bind byEngine(Tx tx, long cid, String engineRef) {
		return tx.queryOne("SELECT * FROM lore_bind WHERE campaign_id = ? AND engine_ref = ?", cid, engineRef)
				.map(Binds::of).orElse(null);
	}

	/** Work taken takes on the deeds done on its want while none was taken: terms agreed first. */
	static long insert(Tx tx, long cid, Kind kind, String engineRef, String worldRef, String state) {
		var cols = new java.util.HashMap<String, Object>(
				Map.of("campaign_id", cid, "kind", kind.name(), "world_ref", worldRef, "state", state));
		cols.put("engine_ref", engineRef);
		long id = tx.insert("lore_bind", cols);
		for (Row r : kind == Kind.WORK ? tx.query("SELECT * FROM lore_deed WHERE campaign_id = ?", cid)
				: List.<Row> of()) {
			Map<String, Object> p = new java.util.LinkedHashMap<>(r.map("payload_json"));
			if (worldRef.equals(p.get("want")) && p.get("bind") instanceof Number n && n.longValue() == 0) {
				p.put("bind", id);
				tx.update("lore_deed", r.id(),
						Map.of("payload_json", Json.write(p), "revision", r.lng("revision") + 1));
			}
		}
		return id;
	}

	/** The open taking of the want, which a deed on it is done on; 0 while none is taken. */
	static long taking(Tx tx, long cid, String want) {
		return all(tx, cid, Kind.WORK).stream()
				.filter(b -> b.worldRef.equals(want) && b.state.equals(Work.State.TAKEN.name())).mapToLong(Bind::id)
				.max().orElse(0);
	}

	/**
	 * The deeds done on one taking of a want, so that two takings of the same want, one after the
	 * other, do not share an advance or a claim: those written for it; and, of rows from before
	 * deeds named their taking, those from the day it was taken to the day the next one was.
	 */
	static List<Deeds.Deed> deeds(Tx tx, long cid, Bind b) {
		List<Bind> takings = all(tx, cid, Kind.WORK).stream().filter(t -> t.worldRef.equals(b.worldRef))
				.sorted(Comparator.comparingLong(t -> taken(tx, t))).toList();
		List<Deeds.Deed> out = new ArrayList<>();
		for (Row r : tx.query("SELECT * FROM lore_deed WHERE campaign_id = ? ORDER BY month, seq", cid)) {
			Deeds.Deed d = Deeds.of(r);
			long at = WorldStore.minute(d.month(), d.day());
			if (b.worldRef.equals(d.want()) && (r.map("payload_json").get("bind") instanceof Number n
					? n.longValue() == b.id
					: b.equals(takings.stream().filter(t -> taken(tx, t) <= at).reduce((x, y) -> y).orElse(null)))) {
				out.add(d);
			}
		}
		return out;
	}

	/** The first minute of the day the work was taken; work done unasked, before all. */
	private static long taken(Tx tx, Bind b) {
		return b.engineRef == null ? Long.MIN_VALUE : tx.get("quest", Ref.id(b.engineRef, "quest")).lng("game_seq")
				/ WorldStore.MINUTES_PER_DAY * WorldStore.MINUTES_PER_DAY;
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
				Row q = kind == Kind.WORK && b.engineRef != null ? tx.get("quest", Ref.id(b.engineRef, "quest")) : null;
				if (q != null && q.str("status").equals("COMPLETED") && !b.state.equals(Work.State.DONE.name())) {
					out.add(b.engineRef + " is completed but its work on " + b.worldRef + " is " + b.state.toLowerCase()
							+ ".");
				}
			}
		}
		List<Map<String, Object>> leads = here == World.NONE ? List.of()
				: Leads.of(Knowledge.party(tx, cid), WorldSync.bound(tx, cid), Integer.MAX_VALUE, 1);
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
			throw RpgException.notAllowed(characterName + " is a person of the world: world:ACT {deed: meet, person: \""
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
