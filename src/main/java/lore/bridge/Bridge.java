package lore.bridge;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Predicate;
import lore.ground.Place;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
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
	private static final System.Logger LOG = System.getLogger(Bridge.class.getName());
	private static final List<String> DRIFT = List
			.of("The world was saved under other rules and no longer matches its log hash.");

	/**
	 * The params of world:ACT; the deed says which are read (code design stage 3, section 3; stage
	 * 5a, sections 2 and 3; stage 6, section 2).
	 */
	public record Act(String deed, String province, String person, String realm, Integer coin, Integer amount,
			Integer months, String how, String lead, String quest, String role, String place) {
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
			People.factions(tx, cid, w);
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
			Map<String, Object> map = WorldMapPreparation.initialize(tx, rules, cid,
					campaign.lng("current_location_id"), adventure);
			WorldSync.underMap(tx, cid, (String) map.get("map"));
			return map;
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
		return p == World.NONE ? List.of() : Places.hooks(WorldStore.world(tx, cid), WorldSync.bound(tx, cid), p);
	}

	/**
	 * Once a world exists, the opening must be one of its towns or name where it lies, and the
	 * world's factions, events, places and map are its own (code design stage 5a, section 6).
	 */
	public static List<Violation> setupViolations(Tx tx, long cid, Map<String, Object> adventure) {
		return Binds.setupViolations(WorldStore.world(tx, cid), adventure);
	}

	/**
	 * Refuses what the world decides in a campaign whose world was generated before commit: a
	 * faction or world event of the game master's, a new region or settlement, a character named as
	 * a living person of the world (code design stage 5a, sections 3 and 6).
	 */
	public static void refuse(Tx tx, long cid, String narrativeKind, String locationKind, String characterName) {
		Binds.refuse(tx, cid, narrativeKind, locationKind, characterName);
	}

	/** The engine changed a quest's status (code design stage 5a, section 2). */
	public static void onQuest(Tx tx, long cid, long questId, String status) {
		Work.onQuest(tx, cid, questId, status);
	}

	/** A character's life state became dead in the engine (code design stage 5a, section 3). */
	public static void onDeath(Tx tx, long cid, long characterId, Long by, String cause) {
		People.onDeath(tx, cid, characterId, by, cause);
	}

	/** A location the world made, as world:VIEW place shows it; empty for any other. */
	public static Optional<Map<String, Object>> placeFacts(Tx tx, long cid, long locationId) {
		return Places.facts(tx, cid, locationId);
	}

	/**
	 * The director's `world`: the party's province and the leads (code design stage 5a, section 6).
	 */
	public static Optional<Map<String, Object>> director(Tx tx, long cid) {
		return WorldView.director(tx, cid);
	}

	/**
	 * Runs inside every clock advance, so it returns at once within a day: the months crossed run,
	 * then what the party learns of them (code design stage 5a, section 5).
	 */
	public static List<String> onClockAdvance(Tx tx, long cid, long fromMinutes, long toMinutes) {
		if (fromMinutes / WorldStore.MINUTES_PER_DAY == toMinutes / WorldStore.MINUTES_PER_DAY
				|| WorldStore.world(tx, cid) == null) {
			return List.of();
		}
		boolean month = WorldStore.month(fromMinutes) != WorldStore.month(toMinutes);
		int first = month ? advance(tx, cid, toMinutes) : Integer.MAX_VALUE;
		return News.advance(tx, cid, WorldStore.world(tx, cid), fromMinutes, toMinutes, first);
	}

	/**
	 * The state every tool result carries; empty if the campaign has no world or the party is
	 * outside it (code design stage 6, section 1).
	 */
	public static Optional<Map<String, Object>> now(Tx tx, long cid) {
		return Now.of(tx, cid);
	}

	/**
	 * The market's multiplier for an item type where the party is; empty if the campaign has no
	 * world or the party is outside it (code design stage 7, B2).
	 */
	public static OptionalDouble price(Tx tx, long cid, String itemType) {
		World w = WorldStore.world(tx, cid);
		int here = w == null ? World.NONE : WorldSync.here(tx, cid);
		return here == World.NONE ? OptionalDouble.empty()
				: OptionalDouble.of(Market.multiplier(w, w.provinces[here], Market.Category.of(itemType)));
	}

	/** Empty if the campaign has no world or the party is outside it. */
	public static Optional<Map<String, Object>> context(Tx tx, long cid) {
		return WorldView.brief(tx, cid);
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
	public static Map<String, Object> act(Database db, RulesData rules, String op, String campaignRef, Act act) {
		long cid = Ref.id(campaignRef, Ref.CAMPAIGN);
		// The record's text is its canonical form: the journal only hashes it.
		return db.mutate(Database.Mutation.of("act_world", cid, op, "GM", act.toString()), tx -> {
			Row campaign = Harness.requireMutation(tx, campaignRef, "act_world");
			World w = WorldStore.require(tx, cid);
			Map<String, Object> result = switch (String.valueOf(act.deed()).toLowerCase()) {
			case "take" ->
				Work.take(tx, cid, w, WorldSync.require(WorldSync.here(tx, cid), "The party's province"), act.lead());
			case "resolve" -> Work.resolve(tx, cid, w, act.quest(), act.lead(), act.how());
			case "claim" -> Work.claim(tx, cid, w, WorldSync.here(tx, cid), act.quest(), act.lead());
			case "meet" -> {
				Locals.Local local = People.local(tx, cid, w, "person", act.person(), act.role(), act.place());
				yield local == null ? People.meet(tx, cid, w, rules, act.person())
						: Locals.meet(tx, cid, w, rules, local);
			}
			default -> {
				Deeds.Deed deed = Deeds.resolve(tx, cid, w, WorldSync.here(tx, cid), act);
				int first = w.log.size();
				WorldStore.act(tx, cid, deed);
				WorldSync.months(tx, cid, w, first);
				yield Traces.changed(w, deed, first, Deeds.standing(Deeds.rows(tx, cid)));
			}
			};
			result.put("meta", Harness.meta(campaign, WorldStore.drifted(tx, cid) ? DRIFT : null));
			return result;
		});
	}

	/** {@code role}, {@code place} and {@code who} are read by WHO, MARKET and PERSON (stage 6). */
	public static Map<String, Object> view(
		Database db, String campaignRef, String of, String ref, Integer days, String role, String place, String who) {
		long cid = Ref.id(campaignRef, Ref.CAMPAIGN);
		return db.read(tx -> {
			Row campaign = Harness.campaign(tx, campaignRef);
			World w = WorldStore.require(tx, cid);
			Optional<Realm> realm = People.realm(w, ref);
			Map<String, Long> bound = WorldSync.bound(tx, cid);
			int here = WorldSync.here(tx, cid);
			int[][] roads = WorldStore.days(tx, cid);
			Map<String, Object> result = switch (of == null ? "HERE" : of.toUpperCase()) {
			case "HERE" -> {
				Map<String, Object> view = WorldView.province(w, bound,
						WorldSync.require(here, "The party's province"));
				long clock = GameTime.currentSeq(tx, cid);
				view.put("date", Calendar.forCampaign(tx, cid).dateOf(clock).get("display"));
				view.put("news", News.news(w, roads, here, clock, News.NEWS_ITEMS, e -> true));
				yield view;
			}
			case "PLACE" -> {
				Place at = WorldSync.place(tx, cid, w, ref);
				yield Places.place(w, bound, at, Deeds.emptied(tx, cid, at));
			}
			case "AUDIT" -> new LinkedHashMap<>(Map.of("unmatched", Binds.audit(tx, cid, w, here)));
			case "ROAD" -> Places.road(w, bound, roads, WorldSync.require(here, "The party's province"),
					WorldSync.province(tx, cid, w, ref));
			case "LEADS" -> new LinkedHashMap<>(
					Map.of("leads", Leads.of(w, bound, roads, WorldSync.require(here, "The party's province"),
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
				Realm r = Deeds.realm(w, ref);
				Map<String, Object> view = WorldView.realm(w, r);
				view.put("standing", Deeds.standing(Deeds.rows(tx, cid)).getOrDefault(r.id, 0));
				yield News.newsDays(view, here, roads, r.capital);
			}
			case "PROVINCE" -> {
				int p = WorldSync.province(tx, cid, w, ref);
				yield News.newsDays(WorldView.province(w, bound, p), here, roads, p);
			}
			case "HISTORY" -> {
				if (realm.isPresent() && WorldSync.provinceNamed(w, ref) == World.NONE) {
					yield history(w, realm.get().name, e -> e.namedRealms().contains(realm.get().id));
				}
				int p = WorldSync.province(tx, cid, w, ref);
				yield history(w, w.provinces[p].name, e -> e.namedProvinces().contains(p));
			}
			case "WHO" -> Locals.view(w, Locals.province(tx, cid, w, place), role);
			case "MARKET" -> Market.of(w, Locals.province(tx, cid, w, place));
			case "PERSON" -> Panel.of(tx, cid, w, who, role, place);
			default -> throw RpgException.invalidArgument(
					"of must be here, leads, map, realm, province, history, place, road, audit, who, market or person.");
			};
			result.put("meta", Harness.meta(campaign, WorldStore.drifted(tx, cid) ? DRIFT : null));
			return result;
		});
	}

	/** Runs the world to the clock; returns the log size before, so the new events follow it. */
	private static int advance(Tx tx, long cid, long minutes) {
		int first = WorldStore.advanceTo(tx, cid, WorldStore.month(minutes));
		World w = WorldStore.world(tx, cid);
		WorldSync.months(tx, cid, w, first);
		People.months(tx, cid, w, first);
		if (Binds.decides(tx, cid)) {
			People.factions(tx, cid, w);
		}
		return first;
	}

	/** The chronicle lines naming a realm or a province, oldest first. */
	private static Map<String, Object> history(World w, String of, Predicate<Event> naming) {
		var m = new LinkedHashMap<String, Object>();
		m.put("of", of);
		m.put("lines", WorldView.lines(w, naming, World.NEVER, WorldView.HISTORY_LINES, false));
		return m;
	}

}
