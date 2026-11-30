package lore.bridge;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import lore.ground.Place;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.dice.RollService;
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

	/** The params of world:ACT (kernel A2, B3), one shape for every deed; coin in copper. */
	public record Act(String deed, String to, String what, Long coin, Integer amount, String terms, Integer share,
			Integer weeks, Integer days, String by, Boolean seen, String knownAs, String how, Boolean truth,
			String judged, String skill, String role, String place, String of, String topic, String text) {
		static Act of(String deed, String to, String how) {
			return new Act(deed, to, null, null, null, null, null, null, null, null, null, null, how, null, null, null,
					null, null, null, null, null);
		}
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

	/** Drops the world held in memory: nothing a rolled-back preview did to it survives. */
	public static void forget(Database db, long cid) {
		db.read(tx -> {
			WorldStore.forget(cid);
			return null;
		});
	}

	/** Setup draws the region map from a world generated before commit, unless one was authored. */
	public static boolean drawsMap(Tx tx, long cid, Map<String, Object> adventure) {
		return WorldStore.world(tx, cid) != null && !adventure.containsKey("world_map");
	}

	/** Publishes the world's region map (stage 4b, section 4); one refused stays a draft. */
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
		return Places.hooks(tx, cid, fromLocationId, toLocationId);
	}

	/** With a world, the opening is one of its towns (code design stage 5a, section 6). */
	public static List<Violation> setupViolations(Tx tx, long cid, Map<String, Object> adventure) {
		return Binds.setupViolations(WorldStore.world(tx, cid), adventure);
	}

	/** Refuses the game master what the world decides (code design stage 5a, sections 3 and 6). */
	public static void refuse(Tx tx, long cid, String narrativeKind, String locationKind, String characterName) {
		Binds.refuse(tx, cid, narrativeKind, locationKind, characterName);
	}

	/** The engine changed a quest's status (code design stage 5a, section 2). */
	public static void onQuest(Tx tx, long cid, long questId, String status) {
		Promises.onQuest(tx, cid, questId, status);
	}

	/** The engine's tools moved coin or a thing (its new entry): recorded as the deed it is. */
	public static List<String> onPassed(Tx tx, long cid, String from, String to, long cp, String entry, String what) {
		return Moves.passed(tx, cid, from, to, cp, entry, what);
	}

	/** The engine's trade with {@code merchant}: its refusal of the price, or null and recorded. */
	public static Map<String, Object> onTrade(
		Tx tx, RulesData rules, RollService roller, long cid, String merchant, boolean buying, String what, long listed,
		long price) {
		return Moves.traded(tx, rules, roller, cid, merchant, buying, what, listed, price);
	}

	/** A party membership became {@code state}: refused for one of the world not hired. */
	public static void onMembership(Tx tx, long cid, long character, String state) {
		Moves.joined(tx, cid, character, state);
	}

	/** A grant to the party (or an override's): refused unless what holds it pays. */
	public static void onGrant(Tx tx, long cid, String source, String name, long cp, String reason) {
		Moves.granted(tx, cid, source, name, cp, reason);
	}

	/** A cash flow the game master defines or changes: refused to or from one of the world. */
	public static void onFlow(Tx tx, long cid, String from, String to, String name) {
		Moves.flow(tx, cid, from, to, name);
	}

	/** An encounter ended: a den whose foes are all dead or fled is harmed. */
	public static List<String> onFightEnd(Tx tx, long cid, long encounter) {
		return Kernel.after(tx, cid, () -> Foes.fought(tx, cid, encounter));
	}

	/** Before the clock's cash flows run: the keep priced here, rations eaten on the road. */
	public static List<String> onDays(Tx tx, long cid, long fromMinutes, long toMinutes) {
		return Kernel.after(tx, cid, () -> Market.days(tx, cid, fromMinutes, toMinutes));
	}

	/** A character's life state became dead in the engine (code design stage 5a, section 3). */
	public static void onDeath(Tx tx, long cid, long characterId, Long by, String cause) {
		Kernel.after(tx, cid, () -> People.onDeath(tx, cid, characterId, by, cause));
	}

	/** A location the world made, as world:VIEW place shows it; empty for any other. */
	public static Optional<Map<String, Object>> placeFacts(Tx tx, long cid, long locationId) {
		return Places.facts(tx, cid, locationId);
	}

	/** The director's `world`: the party's province and the leads (stage 5a, section 6). */
	public static Optional<Map<String, Object>> director(Tx tx, long cid) {
		return WorldView.director(tx, cid);
	}

	/** In every clock advance; at once within a day (code design stage 5a, section 5). */
	public static List<String> onClockAdvance(Tx tx, long cid, long fromMinutes, long toMinutes) {
		if (fromMinutes / WorldStore.MINUTES_PER_DAY == toMinutes / WorldStore.MINUTES_PER_DAY
				|| WorldStore.world(tx, cid) == null) {
			return List.of();
		}
		boolean month = WorldStore.month(fromMinutes) != WorldStore.month(toMinutes);
		int first = month ? advance(tx, cid, toMinutes) : Integer.MAX_VALUE;
		return Kernel.after(tx, cid,
				() -> News.advance(tx, cid, WorldStore.world(tx, cid), fromMinutes, toMinutes, first));
	}

	/** What a stride or journey brought the band (POLISH 3, 4); empty outside the world. */
	public record Learned(List<String> came, List<String> people, List<String> near, List<String> far) {
	}

	public static Optional<Learned> learned(Tx tx, long cid, long fromMinutes, long toMinutes) {
		return WorldStore.world(tx, cid) == null || WorldSync.here(tx, cid) == World.NONE ? Optional.empty()
				: Optional.of(News.learned(tx, cid, fromMinutes, toMinutes));
	}

	/** The second by {@code target} at which one acts on a grievance, or null (POLISH 4). */
	public static Long nextComing(Tx tx, long cid, long target) {
		return Redress.next(tx, cid, target);
	}

	/** The deeds on grievances due by {@code seconds}; one that comes to the band interrupts. */
	public static List<Map<String, Object>> comings(Tx tx, long cid, long seconds) {
		return Redress.due(tx, cid, seconds / 60);
	}

	/** The state every tool result carries; empty outside the world (stage 6, section 1). */
	public static Optional<Object> now(Tx tx, long cid) {
		return Now.of(tx, cid);
	}

	/** The market's multiplier for an item type here; empty outside the world (stage 7, B2). */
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

	/** A deed through the kernel's pipeline, in one transaction; a replay is not applied again. */
	public static Map<String, Object> act(
		Database db, RulesData rules, RollService roller, String op, String campaignRef, Act act) {
		long cid = Ref.id(campaignRef, Ref.CAMPAIGN);
		// The record's text is its canonical form: the journal only hashes it.
		return db.mutate(Database.Mutation.of("act_world", cid, op, "GM", act.toString()), tx -> {
			Row campaign = Harness.requireMutation(tx, campaignRef, "act_world");
			World w = WorldStore.require(tx, cid);
			Map<String, Object> result = Kernel.act(new Kernel.Call(tx, cid, w, rules, roller, act));
			if (Binds.decides(tx, cid)) {
				People.factions(tx, cid, w);
			}
			result.put("meta", Harness.meta(campaign, WorldStore.drifted(tx, cid) ? DRIFT : null));
			return result;
		});
	}

	/** role, place, who: WHO, MARKET and PERSON; about, since: PERSON. */
	public static Map<String, Object> view(
		Database db, String campaignRef, String of, String ref, Integer days, String role, String place, String who,
		String about, Integer since) {
		long cid = Ref.id(campaignRef, Ref.CAMPAIGN);
		return db.read(tx -> {
			Row campaign = Harness.campaign(tx, campaignRef);
			World w = WorldStore.require(tx, cid);
			Map<String, Long> bound = WorldSync.bound(tx, cid);
			int here = WorldSync.here(tx, cid);
			Map<String, Object> result = switch (of == null ? "HERE" : of.toUpperCase()) {
			case "HERE" -> WorldView.here(tx, cid, w, bound, here);
			case "PLACE" -> {
				Place at = WorldSync.place(tx, cid, w, ref);
				Map<String, Object> view = Places.place(tx, cid, w, at);
				view.put("written", Flesh.written(tx, cid, w, at.key(), World.NONE, at.province()));
				yield view;
			}
			case "AUDIT" -> new LinkedHashMap<>(Map.of("unmatched", Binds.audit(tx, cid, w, here)));
			case "ROAD" -> Places.road(w, bound, WorldSync.require(here, "The party's province"),
					WorldSync.province(tx, cid, w, ref));
			case "LEADS" -> new LinkedHashMap<>(Map.of("leads", Leads.of(Knowledge.party(tx, cid), bound,
					days == null ? Leads.DEFAULT_DAYS : days, Work.swords(tx, cid), Binds.met(tx, cid))));
			case "MAP" -> Far.map(Far.known(tx, cid, w.landed().getFirst().capital));
			case "REALM" -> Far.realm(Far.known(tx, cid, Deeds.realm(w, ref).capital), Deeds.realm(w, ref));
			case "PROVINCE" -> Far.province(Knowledge.party(tx, cid), bound, WorldSync.province(tx, cid, w, ref));
			case "HISTORY" -> Far.history(tx, cid, w, ref);
			case "WHO" -> Panel.view(w, Locals.province(tx, cid, w, place), role, Hire.gone(tx, cid).keySet());
			case "MARKET" -> Market.of(w, Locals.province(tx, cid, w, place));
			case "PERSON" -> Panel.of(tx, cid, w, who, role, place, about, since);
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
		Seasons.roads(tx, cid, w);
		People.months(tx, cid, w, first);
		if (Binds.decides(tx, cid)) {
			People.factions(tx, cid, w);
		}
		return first;
	}
}
