package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolResponse;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lore.bridge.Worlds;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.dice.ScriptedRollService;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;

/** Ask first and one shape (Lore code design "ask first", sections 2, 3 and 5). */
class PreviewTest {

	/**
	 * Test 1: a previewed purchase, journey, rest and time advance cost something and change
	 * nothing.
	 */
	@Test
	void aPreviewReturnsItsCostAndLeavesEverythingAsItWas() throws Exception {
		try (Engine engine = engine(tempDb("preview-cost"))) {
			String[] road = onTheRoad(engine);
			String campaign = road[0], elsewhere = road[1];
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			var before = engine.db().snapshot(cid);
			String hash = Worlds.world(engine.db(), cid).log.hash();
			Map<String, Object> journey = preview(
					rpgWorld(engine).worldTravel("MOVE_PARTY", campaign, op(), params("to", elsewhere)));
			Map<String, Object> purchase = preview(rpg(engine).inventory("TRADE", campaign, op(),
					params("character", "character:1", "kind", "BUY", "item", "Rations", "quantity", 2)));
			Map<String, Object> rest = preview(rpg(engine).restTime("REST", campaign, op(), params("kind", "LONG")));
			Map<String, Object> advance = preview(
					rpg(engine).restTime("ADVANCE", campaign, op(), params("minutes", 90)));
			assertEquals(List.of("PLANNED", "the road may interrupt it", journey.get("total_seconds")),
					List.of(journey.get("status"), journey.get("road"), journey.get("remaining_seconds")));
			assertEquals(((Number) journey.get("total_seconds")).intValue() / 60, cost(journey).get("minutes"));
			assertEquals(-100, ((Map<?, ?>) cost(purchase).get("coin_cp")).get("character:1"), purchase.toString());
			assertEquals(480, cost(rest).get("minutes"), rest.toString());
			assertEquals(90, cost(advance).get("minutes"), advance.toString());
			assertEquals(before, engine.db().snapshot(cid));
			assertEquals(hash, Worlds.world(engine.db(), cid).log.hash());
			assertEquals(position(engine, cid), ((Number) journey.get("token")).longValue());
		}
	}

	/** Test 2: a previewed check and attack say what would be rolled; no die is drawn. */
	@Test
	void aPreviewStopsAtTheRollAndDrawsNoDie() throws Exception {
		try (Engine engine = engine(tempDb("preview-roll"))) {
			String campaign = played(engine);
			String guard = (String) engine.runtime()
					.materialize(op(), campaign, "Guard", "Sentinel", null, null, null, null, false).get("character");
			((ScriptedRollService) engine.roller()).queue(20, 1);
			String encounter = (String) engine.encounters()
					.start(op(), campaign, map("party", List.of("character:1"), "guards", List.of(guard)), null, null,
							null, null, null,
							map("placements", List.of(map("character", "character:1", "x_ft", 0, "y_ft", 0),
									map("character", guard, "x_ft", 5, "y_ft", 0))))
					.get("encounter");
			((ScriptedRollService) engine.roller()).queue(20);
			Map<String, Object> check = preview(rpg(engine).rollCheck("CHECK", campaign, op(),
					params("actor", "character:1", "kind", "SKILL_CHECK", "skill", "Stealth", "difficulty", 15)));
			Map<String, Object> attack = preview(rpg(engine).encounter("ACTION", campaign, op(), params("encounter",
					encounter, "actor", "character:1", "action", map("kind", "ATTACK", "target", guard))));
			assertEquals(Map.of("dice", "1d20+2", "difficulty", 15, "known",
					"as far as known before the engine resolves it"), check.get("would_roll"));
			assertFalse(check.containsKey("total"));
			assertTrue(((String) ((Map<?, ?>) attack.get("would_roll")).get("dice")).startsWith("1d20"),
					attack.toString());
			assertFalse(((ScriptedRollService) engine.roller()).exhausted());
		}
	}

	/**
	 * Test 3: a fresh token commits; a stale one is refused with the new preview; none runs as
	 * before.
	 */
	@Test
	void aStaleTokenIsRefusedWithTheNewPreview() throws Exception {
		try (Engine engine = engine(tempDb("preview-token"))) {
			String campaign = played(engine);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			RpgTools rpg = rpg(engine);
			Object token = preview(rpg.restTime("ADVANCE", campaign, op(), params("minutes", 30))).get("token");
			ok(rpg.restTime("ADVANCE", campaign, op(), Map.of("minutes", 30, "token", token)));
			Object old = preview(rpg.restTime("ADVANCE", campaign, op(), params("minutes", 30))).get("token");
			ok(rpg.restTime("ADVANCE", campaign, op(), Map.of("minutes", 5)));
			Map<?, ?> stale = error(rpg.restTime("ADVANCE", campaign, op(), Map.of("minutes", 30, "token", old)));
			assertEquals("CONFLICT", stale.get("code"));
			assertEquals("The preview is stale.", stale.get("message"));
			Map<?, ?> fresh = (Map<?, ?>) ((Map<?, ?>) stale.get("details")).get("preview");
			assertEquals(position(engine, cid), ((Number) fresh.get("token")).longValue());
			assertEquals(30, ((Map<?, ?>) fresh.get("cost")).get("minutes"));
		}
	}

	/**
	 * Test 4: a wrong call is refused with what the action takes and an example that is accepted as
	 * sent.
	 */
	@Test
	void aRefusalCarriesAnExampleThatIsAccepted() throws Exception {
		try (Engine engine = engine(tempDb("preview-teach"))) {
			String campaign = onTheRoad(engine)[0];
			Map<String, Method> tools = new LinkedHashMap<>();
			Map<String, Object> instances = new LinkedHashMap<>();
			for (Object instance : List.of(rpg(engine), rpgWorld(engine), economy(engine),
					LoreBridgeTest.tools(engine))) {
				for (Method m : instance.getClass().getDeclaredMethods()) {
					if (m.getAnnotation(Tool.class) != null) {
						tools.put(m.getAnnotation(Tool.class).name(), m);
						instances.put(m.getAnnotation(Tool.class).name(), instance);
					}
				}
			}
			Object[][] wrong = {{"session", "OPEN", Map.of("reason", "x")},
					{"campaign_setup", "GET", Map.of("reson", "x")},
					{"character", "SHEET", Map.of("character", "character:1", "detial", "x")},
					{"roll_check", "CHECK",
							Map.of("actor", "character:1", "kind", "SKILL_CHECK", "skill", "Stealth", "dc", 15)},
					{"rest_time", "ADVANCE", Map.of("minutes", 10, "rason", "x")},
					{"inventory", "TRADE",
							Map.of("character", "character:1", "kind", "BUY", "item", "Rations", "reasons", "x")},
					{"economy", "GET_ACCOUNT", Map.of()}, {"world_travel", "TRAVEL_STAT", Map.of()},
					{"narrative", "CONTEXT", Map.of("scope", "SCENE", "reason", "x")},
					{"checkpoints", "OPTION", Map.of()}, {"rules", "SEARCH", Map.of("query", "grapple", "reason", "x")},
					{"world", "VEW", Map.of("of", "here")}};
			for (Object[] call : wrong) {
				Method tool = tools.get((String) call[0]);
				Map<?, ?> refused = error(
						(ToolResponse) tool.invoke(instances.get(call[0]), call[1], campaign, op(), call[2]));
				Map<?, ?> details = (Map<?, ?>) refused.get("details");
				assertNotNull(details.get("expected"), refused.toString());
				Map<?, ?> example = (Map<?, ?>) details.get("example");
				ok((ToolResponse) tool.invoke(instances.get(call[0]), example.get("action"), example.get("campaign"),
						example.get("operation_id"), example.get("params")));
			}
			Map<?, ?> typo = (Map<?, ?>) error(
					rpg(engine).restTime("ADVANCE", campaign, op(), Map.of("minutes", 10, "rason", "x")))
					.get("details");
			assertEquals(List.of("reason"), typo.get("did_you_mean"));
			assertEquals("minutes, reason?", typo.get("expected"));
		}
	}

	/**
	 * Test 5: a place named instead of referenced is resolved when unique, else refused with
	 * candidates.
	 */
	@Test
	void aPlaceNamedIsResolvedWhenUnique() throws Exception {
		try (Engine engine = engine(tempDb("preview-named"))) {
			String[] road = onTheRoad(engine);
			String campaign = road[0], name = road[2];
			preview(rpgWorld(engine).worldTravel("MOVE_PARTY", campaign, op(), params("to", name)));
			Map<?, ?> refused = error(rpgWorld(engine).worldTravel("MOVE_PARTY", campaign, op(),
					params("to", name.substring(0, name.length() - 1))));
			assertTrue(((List<?>) ((Map<?, ?>) refused.get("details")).get("candidates")).stream()
					.anyMatch(c -> ((String) c).endsWith(" " + name)), refused.toString());
		}
	}

	/** Test 6: a single-action tool accepts the common shape, a preview included. */
	@Test
	void aSingleActionToolTakesTheCommonShape() throws Exception {
		try (Engine engine = engine(tempDb("preview-shape"))) {
			String campaign = played(engine);
			assertEquals("MAPS",
					ok(rpg(engine).getInstructions(null, "GET_INSTRUCTIONS", Map.of("topic", "MAPS"))).get("topic"));
			Map<String, Object> override = preview(rpg(engine).applyGmOverride(op(), campaign, null, null, null, null,
					Optional.empty(), "APPLY_GM_OVERRIDE", params("kind", "SET_MONEY", "target", "character:1",
							"effect", Map.of("money", "1 gp"), "reason", "a test")));
			assertTrue(((Map<?, ?>) cost(override).get("coin_cp")).containsKey("character:1"), override.toString());
		}
	}

	/** A campaign on a world, with no travel risk, and a place one road away. */
	private static String[] onTheRoad(Engine engine) {
		String campaign = LoreBridgeTest.campaign(engine, 1, null);
		ok(rpgWorld(engine).worldTravel("DEFINE_TRAVEL_RISK", campaign, op(), Map.of("scope", "DEFAULT", "policy",
				Map.of("frequency_seconds", 14400, "chance_percent", 0, "authored_at_fraction", .5))));
		List<?> roads = (List<?>) LoreAnswerTest
				.now(LoreBridgeTest.tools(engine).world("VIEW", campaign, null, Map.of())).get("roads");
		String go = (String) roads.getFirst();
		String to = go.substring(go.indexOf('(') + 1, go.indexOf(')'));
		return new String[] {campaign, to,
				engine.db().read(tx -> tx.get("location", Ref.id(to, Ref.LOCATION))).str("name")};
	}

	private static String played(Engine engine) {
		String campaign = committedCampaign(engine);
		engine.sessions().bootstrap(op(), campaign, null);
		return campaign;
	}

	private static Map<String, Object> params(Object ... kv) {
		Map<String, Object> m = map(kv);
		m.put("preview", true);
		return m;
	}

	private static Map<String, Object> preview(ToolResponse response) {
		Map<String, Object> result = ok(response);
		assertEquals(true, result.get("preview"), result.toString());
		return result;
	}

	private static Map<?, ?> cost(Map<String, Object> preview) {
		return (Map<?, ?>) preview.get("cost");
	}

	private static long position(Engine engine, long cid) {
		return engine.db()
				.read(tx -> tx.count("SELECT COALESCE(MAX(id), 0) FROM journal_entry WHERE campaign_id = ?", cid));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> ok(ToolResponse response) {
		String text = ((TextContent) response.firstContent()).text();
		assertFalse(response.isError(), text);
		return (Map<String, Object>) Json.readMap(text).get("result");
	}

	private static Map<?, ?> error(ToolResponse response) {
		String text = ((TextContent) response.firstContent()).text();
		assertTrue(response.isError(), text);
		return (Map<?, ?>) Json.readMap(text).get("error");
	}

	private static RpgTools rpg(Engine engine) {
		RpgTools tools = new RpgTools();
		tools.engine = engine;
		return tools;
	}

	private static LivingWorldTools rpgWorld(Engine engine) {
		LivingWorldTools tools = new LivingWorldTools();
		tools.engine = engine;
		return tools;
	}

	private static EconomyTools economy(Engine engine) {
		EconomyTools tools = new EconomyTools();
		tools.engine = engine;
		return tools;
	}
}
