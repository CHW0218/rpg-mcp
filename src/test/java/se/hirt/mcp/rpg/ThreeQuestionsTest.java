package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Code design polish, section 5: a campaign begins in three answers from the player (the tone and
 * limits, who they are, where they begin); everything else takes a default or the engine's
 * proposal, read back once.
 */
class ThreeQuestionsTest {

	@Test
	void fromCreateToTheFirstSceneInAWorldTownTakesThreeAnswers() throws Exception {
		try (Engine engine = engine(tempDb("three-questions"))) {
			Map<String, Object> created = engine.campaigns().create(op(), null, null);
			String campaign = (String) created.get("campaign");
			assertEquals(List.of("tone", "player_character", "opening"), ids(created));
			Map<?, ?> setup = (Map<?, ?>) created.get("setup");
			assertEquals("PEGI_16", ((Map<?, ?>) setup.get("content_profile")).get("profile"));
			assertEquals("ENCOUNTER_RETRY", ((Map<?, ?>) setup.get("continuation")).get("policy"));

			// The first answer: the tone and limits, in the player's words.
			engine.campaigns().updateSetup(op(), campaign, null, map("experience",
					map("tone", "low magic, blades and mud; no chosen one", "excluded_themes", List.of("explicit sex")),
					"content_profile", "PEGI_16"));

			// The second: who they are, in a sentence; the engine proposes the rest and reads it back.
			Map<String, Object> pc = engine.characters()
					.createDraft(op(), campaign,
							map("name", "Ge Liu", "species", "Human", "class", "Fighter", "background", "Soldier",
									"personality", "A pikeman whose count never paid him, raising a band of his own."),
							true);
			assertEquals(List.of("character_review"), ids(pc), pc::toString);
			Map<?, ?> proposed = (Map<?, ?>) pc.get("proposed");
			assertEquals("Defense", proposed.get("fighting_style"), proposed::toString);
			assertEquals(3, ((List<?>) proposed.get("weapon_mastery")).size(), proposed::toString);
			assertEquals(Map.of("STR", 15, "DEX", 14, "CON", 13, "WIS", 12, "INT", 10, "CHA", 8),
					proposed.get("ability_scores"));
			// The player amends in the same reply: the change stands and nothing else is asked.
			Map<String, Object> amended = engine.characters().updateDraft(op(), campaign, (String) pc.get("character"),
					null, map("weapon_mastery", List.of("Spear", "Flail", "Javelin")));
			assertEquals(List.of("character_review"), ids(amended));
			engine.characters().commitDraft(op(), campaign, (String) pc.get("character"), null);

			// The third: where they begin, from the towns the world gives.
			String town = (String) ((Map<?, ?>) ((List<?>) ((Map<?, ?>) ok(
					tools(engine).world("GENERATE", campaign, op(), Map.of("seed", 3L))).get("summary"))
					.get("starting_towns")).getFirst()).get("town");
			Map<String, Object> state = engine.campaigns().updateSetup(op(), campaign, null, map("adventure",
					map("premise", "A band to raise", "opening_location", town, "immediate_goal", "Find work")));
			assertEquals(List.of("campaign_review"), ids(state));
			assertEquals(true, engine.campaigns().validateSetup(campaign).get("valid"));
			engine.campaigns().commitSetup(op(), campaign, null);
			String scene = engine.sessions().bootstrap(op(), campaign, null).toString();
			assertTrue(scene.contains(town), scene);
			Map<String, Object> sheet = engine.characters().characterSheet(campaign, (String) pc.get("character"),
					"FULL");
			assertEquals(1, ((Number) sheet.get("level")).intValue(), sheet::toString);
		}
	}

	private static List<Object> ids(Map<String, Object> result) {
		return ((List<?>) result.get("decisions")).stream().<Object> map(d -> ((Map<?, ?>) d).get("id")).toList();
	}
}
