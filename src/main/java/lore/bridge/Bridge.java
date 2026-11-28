package lore.bridge;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.report.Chronicle;
import se.hirt.mcp.rpg.campaign.SetupDraft;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.harness.Harness;
import se.hirt.mcp.rpg.maps.WorldMapPreparation;
import se.hirt.mcp.rpg.persistence.Database;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.ErrorCode;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.protocol.Violation;
import se.hirt.mcp.rpg.session.Calendar;
import se.hirt.mcp.rpg.session.GameTime;

/** The only class the engine calls (code design stage 2, section 3). */
public final class Bridge {
	/** The first lines of the `here` view, which the context packet carries. */
	private static final Set<String> BRIEF = Set.of("province", "owner", "ruler", "step", "war", "held_by",
			"besieged_by", "deep_wild", "prosperity", "devastation", "unrest", "bands", "events");
	private static final int BRIEF_EVENTS = 3;
	private static final System.Logger LOG = System.getLogger(Bridge.class.getName());
	private static final List<String> DRIFT = List
			.of("The world was saved under other rules and no longer matches its log hash.");

	/** The params of world:ACT; the deed says which are read (code design stage 3, section 3). */
	public record Act(String deed, String province, String person, String realm, String place, Integer coin,
			Integer amount, Integer months, Integer delta, String reason, String trouble, String how, String forWhat) {
	}

	private Bridge() {
	}

	/** Called once the engine's opening rows exist; creates the world if setup did not. */
	public static void onSetupCommit(Tx tx, long cid) {
		boolean generated = WorldStore.world(tx, cid) != null;
		if (!generated) {
			WorldStore.create(tx, cid, cid);
		}
		Row campaign = tx.get("campaign", cid);
		World w = WorldStore.world(tx, cid);
		WorldSync.setup(tx, cid, w, tx.get("location", campaign.lng("current_location_id")),
				campaign.map("adventure_json"));
		// Day 1 is the first day of the world's month (code design stage 4, section 6); a campaign that did
		// not generate its world keeps the engine's calendar.
		if (generated) {
			tx.update("campaign", cid, Map.of("calendar_json", new Calendar(w.year(), w.monthOfYear(), 1).epochJson(),
					"revision", campaign.lng("revision") + 1));
		}
		advance(tx, cid, GameTime.currentSeq(tx, cid));
	}

	/**
	 * Setup draws the region map from a world generated before commit, unless a map was authored.
	 */
	public static boolean drawsMap(Tx tx, long cid, Map<String, Object> adventure) {
		return WorldStore.world(tx, cid) != null && !adventure.containsKey("world_map");
	}

	/**
	 * Publishes the world's region map (code design stage 4b, section 4). A map the engine refuses
	 * stays a draft for the game master's review; setup still commits.
	 */
	public static Map<String, Object> worldMap(Tx tx, RulesData rules, long cid) {
		Row campaign = tx.get("campaign", cid);
		var adventure = new LinkedHashMap<>(campaign.map("adventure_json"));
		adventure.put("world_map", WorldSync.worldMap(tx, cid, WorldStore.world(tx, cid), adventure));
		try {
			return WorldMapPreparation.initialize(tx, rules, cid, campaign.lng("current_location_id"), adventure);
		} catch (RpgException e) {
			if (e.code() != ErrorCode.VALIDATION_FAILED) {
				throw e;
			}
			Object violations = e.details().get("violations");
			LOG.log(System.Logger.Level.WARNING, "The world's map of campaign " + cid + " was refused: " + violations);
			return Map.of("status", "AUTHORING_REQUIRED", "violations", violations);
		}
	}

	/** A journey interruption's lines, of its leg's end province (stage 4b, section 3). */
	public static List<String> road(Tx tx, long cid, long fromLocationId, long toLocationId) {
		int p = WorldSync.province(tx, cid, toLocationId);
		p = p != World.NONE ? p : WorldSync.province(tx, cid, fromLocationId);
		return p == World.NONE ? List.of() : Places.hooks(WorldStore.world(tx, cid), p);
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

	/**
	 * Applies a deed and stores it in one transaction; a replayed operation is not applied again.
	 */
	public static Map<String, Object> act(Database db, String op, String campaignRef, Act act) {
		long cid = Ref.id(campaignRef, Ref.CAMPAIGN);
		// The record's text is its canonical form: the journal only hashes it.
		return db.mutate(Database.Mutation.of("act_world", cid, op, "GM", act.toString()), tx -> {
			Row campaign = Harness.requireMutation(tx, campaignRef, "act_world");
			World w = require(tx, cid);
			Deeds.Deed deed = Deeds.resolve(tx, cid, w, here(tx, cid), act);
			int first = w.log.size();
			WorldStore.act(tx, cid, deed);
			WorldSync.months(tx, cid, w, first);
			Map<String, Object> result = Deeds.changed(w, deed, first, Deeds.standing(Deeds.rows(tx, cid)));
			result.put("meta", Harness.meta(campaign, WorldStore.drifted(tx, cid) ? DRIFT : null));
			return result;
		});
	}

	public static Map<String, Object> view(Database db, String campaignRef, String of, String ref, Integer days) {
		long cid = Ref.id(campaignRef, Ref.CAMPAIGN);
		return db.read(tx -> {
			Row campaign = Harness.campaign(tx, campaignRef);
			World w = require(tx, cid);
			Map<String, Long> bound = WorldSync.bound(tx, cid);
			Optional<Realm> realm = realm(w, ref);
			int here = here(tx, cid);
			int[][] roads = WorldStore.days(tx, cid);
			Map<String, Object> result = switch (of == null ? "HERE" : of.toUpperCase()) {
			case "HERE" -> {
				Map<String, Object> view = WorldView.province(w, bound, require(here, "The party's province"));
				long clock = GameTime.currentSeq(tx, cid);
				view.put("date", Chronicle.date(w.month) + " D"
						+ (Math.floorMod(clock, WorldStore.MINUTES_PER_MONTH) / WorldStore.MINUTES_PER_DAY + 1));
				view.put("news", WorldView.news(w, roads, here, clock));
				yield view;
			}
			case "PLACE" -> {
				Place place = place(tx, cid, w, ref);
				yield Places.place(w, place, Deeds.rows(tx, cid).stream()
						.anyMatch(d -> d.kind() == Deeds.Kind.EMPTY_SITE && d.target() == place.cause()));
			}
			case "ROAD" -> Places.road(w, roads, require(here, "The party's province"), province(tx, cid, w, ref));
			case "LEADS" ->
				new LinkedHashMap<>(Map.of("leads", Leads.of(w, bound, roads, require(here, "The party's province"),
						days == null ? Leads.DEFAULT_DAYS : days, Deeds.rows(tx, cid))));
			case "MAP" -> {
				Map<String, Object> view = WorldView.map(w);
				if (here != World.NONE) {
					var far = new LinkedHashMap<String, Integer>();
					Arrays.stream(w.provinces).forEach(p -> far.put(p.name, roads[here][p.id]));
					view.put("news_days", far);
				}
				yield view;
			}
			case "REALM" -> {
				Realm r = realm.orElseThrow(() -> RpgException.notFound("Realm " + ref));
				Map<String, Object> view = WorldView.realm(w, r);
				view.put("standing", Deeds.standing(Deeds.rows(tx, cid)).getOrDefault(r.id, 0));
				yield newsDays(view, here, roads, r.capital);
			}
			case "PROVINCE" -> {
				int p = province(tx, cid, w, ref);
				yield newsDays(WorldView.province(w, bound, p), here, roads, p);
			}
			case "HISTORY" -> {
				if (realm.isPresent()) {
					yield history(w, realm.get().name, e -> e.namedRealms().contains(realm.get().id));
				}
				int p = province(tx, cid, w, ref);
				yield history(w, w.provinces[p].name, e -> e.namedProvinces().contains(p));
			}
			default -> throw RpgException
					.invalidArgument("of must be here, leads, map, realm, province, history, place or road.");
			};
			result.put("meta", Harness.meta(campaign, WorldStore.drifted(tx, cid) ? DRIFT : null));
			return result;
		});
	}

	private static World require(Tx tx, long cid) {
		World w = WorldStore.world(tx, cid);
		if (w == null) {
			throw RpgException.notFound("A world for campaign:" + cid);
		}
		return w;
	}

	/**
	 * The party knows a far place only as it was this many road days ago; absent outside the world.
	 */
	private static Map<String, Object> newsDays(Map<String, Object> view, int here, int[][] roads, int province) {
		if (here != World.NONE && province != World.NONE) {
			view.put("news_days", roads[here][province]);
		}
		return view;
	}

	private static void advance(Tx tx, long cid, long minutes) {
		int first = WorldStore.advanceTo(tx, cid, WorldStore.month(minutes));
		WorldSync.months(tx, cid, WorldStore.world(tx, cid), first);
	}

	/** The chronicle lines naming a realm or a province, oldest first. */
	private static Map<String, Object> history(World w, String of, Predicate<Event> naming) {
		var m = new LinkedHashMap<String, Object>();
		m.put("of", of);
		m.put("lines", WorldView.lines(w, naming, World.NEVER, WorldView.HISTORY_LINES, false));
		return m;
	}

	/** The party's province, or World.NONE. */
	private static int here(Tx tx, long cid) {
		Row campaign = tx.get("campaign", cid);
		return campaign.isNull("current_location_id") ? World.NONE
				: WorldSync.province(tx, cid, campaign.lng("current_location_id"));
	}

	/** By name or `realm:{id}`. */
	static Optional<Realm> realm(World w, String ref) {
		if (ref != null && ref.startsWith("realm:")) {
			return Optional.ofNullable(w.realm(Integer.parseInt(ref.substring("realm:".length()))));
		}
		return w.realms.stream().filter(r -> r.name.equalsIgnoreCase(ref)).findFirst();
	}

	/** The place of the world a location ref names. */
	static Place place(Tx tx, long cid, World w, String ref) {
		Long location = Ref.id(ref, Ref.LOCATION);
		Map<String, Long> bound = WorldSync.bound(tx, cid);
		return Ground.places(w, province(tx, cid, w, ref)).stream().filter(p -> location.equals(bound.get(p.key())))
				.findFirst().orElseThrow(() -> RpgException.notFound("A place of the world at " + ref));
	}

	/** By name or by the ref of a location in it. */
	static int province(Tx tx, long cid, World w, String ref) {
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
