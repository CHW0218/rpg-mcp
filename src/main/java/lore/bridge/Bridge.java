package lore.bridge;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.campaign.SetupDraft;
import se.hirt.mcp.rpg.harness.Harness;
import se.hirt.mcp.rpg.persistence.Database;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.protocol.Violation;
import se.hirt.mcp.rpg.session.GameTime;

/** The only class the engine calls (code design stage 2, section 3). */
public final class Bridge {
	/** The first lines of the `here` view, which the context packet carries. */
	private static final Set<String> BRIEF = Set.of("province", "owner", "ruler", "step", "war", "held_by",
			"besieged_by", "deep_wild", "prosperity", "devastation", "unrest", "bands", "events");
	private static final int BRIEF_EVENTS = 3;
	private static final List<String> DRIFT = List
			.of("The world was saved under other rules and no longer matches its log hash.");

	private Bridge() {
	}

	/** Called once the engine's opening rows exist; creates the world if setup did not. */
	public static void onSetupCommit(Tx tx, long cid) {
		if (WorldStore.world(tx, cid) == null) {
			WorldStore.create(tx, cid, cid);
		}
		Row campaign = tx.get("campaign", cid);
		WorldSync.setup(tx, cid, WorldStore.world(tx, cid), tx.get("location", campaign.lng("current_location_id")),
				campaign.map("adventure_json"));
		advance(tx, cid, GameTime.currentSeq(tx, cid));
	}

	/** Once a world exists, the opening must be one of its towns or name where it lies. */
	public static List<Violation> setupViolations(Tx tx, long cid, Map<String, Object> adventure) {
		World w = WorldStore.world(tx, cid);
		String opening = SetupDraft.openingLocationName(adventure);
		boolean placed = w == null
				|| Arrays.stream(w.provinces).anyMatch(p -> !p.wild() && p.name.equalsIgnoreCase(opening))
				|| WorldSync.openingProvince(w, adventure) != World.NONE;
		return placed ? List.of() : List.of(new Violation("adventure.opening_location", "WORLD_PLACE",
				"The opening location must lie in the world: call world:GENERATE, pick one of its starting towns, and set "
						+ "adventure.opening_location to that town or adventure.region to it."));
	}

	/** Cheap unless the clock crossed into a new month: it runs inside every clock advance. */
	public static void onClockAdvance(Tx tx, long cid, long fromMinutes, long toMinutes) {
		if (WorldStore.month(fromMinutes) != WorldStore.month(toMinutes) && WorldStore.world(tx, cid) != null) {
			advance(tx, cid, toMinutes);
		}
	}

	/** Empty if the campaign has no world or the party is outside it. */
	public static Optional<Map<String, Object>> context(Tx tx, long cid) {
		World w = WorldStore.world(tx, cid);
		int province = w == null ? World.NONE : here(tx, cid);
		if (province == World.NONE) {
			return Optional.empty();
		}
		Map<String, Object> view = WorldView.province(w, WorldSync.bound(tx, cid), province);
		view.keySet().retainAll(BRIEF);
		List<?> events = (List<?>) view.get("events");
		view.put("events", events.subList(Math.max(0, events.size() - BRIEF_EVENTS), events.size()));
		return Optional.of(view);
	}

	public static Map<String, Object> generate(Database db, String op, String campaignRef, Long seed) {
		long cid = Ref.id(campaignRef, Ref.CAMPAIGN);
		var args = new LinkedHashMap<String, Object>();
		args.put("campaign", campaignRef);
		args.put("seed", seed);
		return db.mutate(Database.Mutation.of("generate_world", cid, op, "GM", args), tx -> {
			Row campaign = Harness.requireMutation(tx, campaignRef, "generate_world");
			WorldStore.create(tx, cid, seed == null ? cid : seed);
			var result = new LinkedHashMap<String, Object>();
			result.put("summary", WorldView.summary(WorldStore.world(tx, cid)));
			result.put("meta", Harness.meta(campaign, WorldStore.drifted(tx, cid) ? DRIFT : null));
			return result;
		});
	}

	public static Map<String, Object> view(Database db, String campaignRef, String of, String ref) {
		long cid = Ref.id(campaignRef, Ref.CAMPAIGN);
		return db.read(tx -> {
			Row campaign = Harness.campaign(tx, campaignRef);
			World w = WorldStore.world(tx, cid);
			if (w == null) {
				throw RpgException.notFound("A world for " + campaignRef);
			}
			Map<String, Long> bound = WorldSync.bound(tx, cid);
			Optional<Realm> realm = realm(w, ref);
			Map<String, Object> result = switch (of == null ? "HERE" : of.toUpperCase()) {
			case "HERE" -> WorldView.province(w, bound, require(here(tx, cid), "The party's province"));
			case "MAP" -> WorldView.map(w);
			case "REALM" -> WorldView.realm(w, realm.orElseThrow(() -> RpgException.notFound("Realm " + ref)));
			case "PROVINCE" -> WorldView.province(w, bound, province(tx, cid, w, ref));
			case "HISTORY" -> {
				if (realm.isPresent()) {
					yield history(w, realm.get().name, n -> n.realms().contains(realm.get().id));
				}
				int p = province(tx, cid, w, ref);
				yield history(w, w.provinces[p].name, n -> n.provinces().contains(p));
			}
			default -> throw RpgException.invalidArgument("of must be here, map, realm, province or history.");
			};
			result.put("meta", Harness.meta(campaign, WorldStore.drifted(tx, cid) ? DRIFT : null));
			return result;
		});
	}

	private static void advance(Tx tx, long cid, long minutes) {
		int first = WorldStore.advanceTo(tx, cid, WorldStore.month(minutes));
		WorldSync.months(tx, cid, WorldStore.world(tx, cid), first);
	}

	/** The chronicle lines naming a realm or a province, oldest first. */
	private static Map<String, Object> history(World w, String of, Predicate<WorldView.Named> naming) {
		var m = new LinkedHashMap<String, Object>();
		m.put("of", of);
		m.put("lines", WorldView.lines(w, naming, World.NEVER, WorldView.HISTORY_LINES));
		return m;
	}

	/** The party's province, or World.NONE. */
	private static int here(Tx tx, long cid) {
		Row campaign = tx.get("campaign", cid);
		return campaign.isNull("current_location_id") ? World.NONE
				: WorldSync.province(tx, cid, campaign.lng("current_location_id"));
	}

	/** By name or `realm:{id}`. */
	private static Optional<Realm> realm(World w, String ref) {
		if (ref != null && ref.startsWith("realm:")) {
			return Optional.ofNullable(w.realm(Integer.parseInt(ref.substring("realm:".length()))));
		}
		return w.realms.stream().filter(r -> r.name.equalsIgnoreCase(ref)).findFirst();
	}

	/** By name or by the ref of a location in it. */
	private static int province(Tx tx, long cid, World w, String ref) {
		if (ref != null && ref.startsWith(Ref.LOCATION + ":")) {
			return require(WorldSync.province(tx, cid, Ref.id(ref, Ref.LOCATION)), "The province of " + ref);
		}
		return require(WorldSync.provinceNamed(w, ref), "Province " + ref);
	}

	private static int require(int province, String what) {
		if (province == World.NONE) {
			throw RpgException.notFound(what);
		}
		return province;
	}
}
