/*
 * Copyright (C) 2026 Marcus Hirt
 *
 * This software is free:
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 * 1. Redistributions of source code must retain the above copyright
 *    notice, this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright
 *    notice, this list of conditions and the following disclaimer in the
 *    documentation and/or other materials provided with the distribution.
 * 3. The name of the author may not be used to endorse or promote products
 *    derived from this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE AUTHOR ``AS IS'' AND ANY EXPRESSED OR
 * IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES
 * OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 * IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY DIRECT, INDIRECT,
 * INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT
 * NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF
 * THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.dice.ScriptedRollService;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * Faults found by the fourth play-test: refusals that teach, unfinished characters, table habits.
 */
class Playtest4Test {

	/** A1: the example of a wrong shape shows the right one, never the value refused. */
	@Test
	void aRefusalShowsTheRightShapeNotTheRejectedValue() throws Exception {
		try (Engine engine = engine(tempDb("pt4-shapes"))) {
			String campaign = played(engine);
			RpgTools rpg = rpg(engine);
			MapTools maps = new MapTools();
			maps.engine = engine;
			assertEquals(Map.of("party", List.of("character:1"), "foes", List.of("character:2")),
					example(rpg.encounter("START", campaign, op(), Map.of("sides", List.of("character:1"))))
							.get("sides"));
			assertEquals(Map.of("character:1", 1),
					example(rpg.restTime("REST", campaign, op(), Map.of("kind", "SHORT", "hit_dice", 1)))
							.get("hit_dice"));
			assertEquals(Map.of("kind", "SCENE"),
					example(maps.mapPlay("FIND", campaign, null, Map.of("query", "wolf"))).get("query"));
			assertEquals("NOTABLE", example(rpg.chronicle("RECORD_MEMORY", campaign, op(),
					Map.of("type", "NOTE", "summary", "a howl", "importance", 3))).get("importance"));
			Map<?, ?> typo = example(rpg.rollCheck("CHECK", campaign, op(),
					Map.of("actor", "character:1", "kind", "SKILL_CHECK", "skill", "animl handling")));
			assertEquals("srd5e:skill/animal-handling", typo.get("skill"));
			ok(rpg.rollCheck("CHECK", campaign, op(),
					map("actor", "character:1", "kind", "SKILL_CHECK", "skill", typo.get("skill"))));
			// A4: render_map takes the common shape and its refusal says what it takes.
			Map<?, ?> render = (Map<?, ?>) error(
					maps.render(campaign, null, java.util.Optional.empty(), java.util.Optional.empty(),
							java.util.Optional.empty(), java.util.Optional.empty(), "RENDER", Map.of("audience", "GM")))
					.get("details");
			assertEquals(Map.of("map", "<map>", "audience", "GM"), ((Map<?, ?>) render.get("example")).get("params"));
		}
	}

	/** A2, A3: a name in any common spelling is taken; a preview needs no operation id. */
	@Test
	void aPlainNameIsTakenWhenItIsUnambiguous() throws Exception {
		try (Engine engine = engine(tempDb("pt4-names"))) {
			String campaign = played(engine);
			RpgTools rpg = rpg(engine);
			Object rolled = null;
			for (String skill : List.of("animal_handling", "Animal Handling", "animal-handling", "sleight_of_hand")) {
				rolled = ((Map<?, ?>) ok(rpg.rollCheck("CHECK", campaign, op(),
						Map.of("actor", "character:1", "kind", "SKILL_CHECK", "skill", skill))).get("roll"))
						.get("roll_ref");
			}
			// C10b: Heroic Inspiration rerolls the die in the engine.
			((ScriptedRollService) engine.roller()).queue(17);
			Map<?, ?> reroll = (Map<?, ?>) ok(rpg.character("RUNTIME_CHANGE", campaign, op(),
					Map.of("character", "character:1", "change",
							Map.of("kind", "USE_RESOURCE", "resource", "heroic_inspiration", "reroll", rolled))))
					.get("reroll");
			assertEquals(List.of(17), ((Map<?, ?>) reroll.get("roll")).get("dice"));
			String wolf = creature(engine, campaign, "Wolf", "Grey");
			ok(rpg.inventory("GRANT_LOOT", campaign, op(),
					Map.of("to", "character:1", "money", "5 gp", "reason", "wages")));
			assertEquals("srd5e:item/rations", ok(rpg.inventory("TRADE", campaign, op(),
					Map.of("character", "Richard Greystone", "kind", "BUY", "item", "Rations", "merchant", "grey")))
					.get("item"));
			ok(rpg.character("RUNTIME_CHANGE", campaign, op(), Map.of("character", "character:1", "change",
					Map.of("kind", "ADD_CONDITION", "condition", "Frightened", "source", "Grey"))));
			assertEquals((Long) Ref.id(wolf, Ref.CHARACTER),
					engine.db()
							.read(tx -> tx
									.queryOne("SELECT source_character_id FROM active_effect WHERE character_id = 1")
									.orElseThrow().lng("source_character_id")));
			creature(engine, campaign, "Wolf", "Grey");
			Map<?, ?> twice = error(rpg.inventory("TRADE", campaign, op(),
					Map.of("character", "character:1", "kind", "BUY", "item", "Rations", "merchant", "Grey")));
			assertEquals(2, ((List<?>) ((Map<?, ?>) twice.get("details")).get("candidates")).size(), twice::toString);
			Map<String, Object> preview = ok(
					rpg.restTime("ADVANCE", campaign, null, Map.of("minutes", 5, "preview", true)));
			assertEquals(true, preview.get("preview"));
		}
	}

	/** B6: a level 1 rogue is offered Expertise, cannot commit without it, and checks double it. */
	@Test
	void aRogueChoosesExpertiseAndItsChecksDoubleTheBonus() throws Exception {
		try (Engine engine = engine(tempDb("pt4-rogue"))) {
			String campaign = (String) engine.campaigns().create(op(), null, "srd5e").get("campaign");
			engine.campaigns().updateSetup(op(), campaign, null, map("player_age", 40));
			String pc = (String) engine.characters()
					.createDraft(op(), campaign,
							map("species", "Dwarf", "class", "Rogue", "weapon_mastery", MASTERY.subList(0, 2)), true)
					.get("character");
			engine.characters().generateAbilityScores(op(), campaign, pc, null);
			Map<String, Object> drafted = engine.characters().updateDraft(op(), campaign, pc, null,
					map("name", "Nim", "ability_scores",
							map("STR", 15, "DEX", 14, "CON", 13, "INT", 12, "WIS", 10, "CHA", 8), "background",
							"Criminal", "background_ability_scores", map("DEX", 2, "CON", 1), "skills",
							List.of("Acrobatics", "Perception", "Investigation", "Insight")));
			Map<?, ?> offered = ((List<?>) engine.characters().choices(campaign, "SKILLS", pc).get("decisions"))
					.stream().map(d -> (Map<?, ?>) d).filter(d -> "expertise".equals(d.get("id"))).findFirst()
					.orElseThrow(() -> new AssertionError(drafted));
			assertEquals(6, ((List<?>) offered.get("options")).size(), offered::toString);
			assertTrue(engine.characters().validateDraft(campaign, pc).get("violations").toString()
					.contains("Rogue gains Expertise in 2 skill proficiencies"));
			engine.characters().updateDraft(op(), campaign, pc, null,
					map("expertise", List.of("stealth", "Perception")));
			assertFalse(
					engine.characters().validateDraft(campaign, pc).get("violations").toString().contains("expertise"));
			engine.db().mutate(se.hirt.mcp.rpg.persistence.Database.Mutation.of("fixture", 1L, op(), "GM", null),
					tx -> {
						tx.update("campaign", 1L, Map.of("harness_state", "EXPLORATION"));
						tx.update("character", Ref.id(pc, Ref.CHARACTER), Map.of("lifecycle", "ACTIVE"));
						return Map.of();
					});
			Map<String, Object> stealth = engine.checks().resolveCheck(op(), campaign, pc, "SKILL_CHECK", null,
					"Stealth", null, null, null);
			assertEquals(4, stealth.get("proficiency_bonus"), "doubled: 2 x 2");
			assertEquals(2,
					engine.checks().resolveCheck(op(), campaign, pc, "SKILL_CHECK", null, "Insight", null, null, null)
							.get("proficiency_bonus"));
		}
	}

	/**
	 * C8, C9, D15: a thing with no encoded effect is used up; a guest travels; a table gives its
	 * rows.
	 */
	@Test
	void suppliesAreUsedUpGuestsTravelAndTablesGiveRows() throws Exception {
		try (Engine engine = engine(tempDb("pt4-table"))) {
			String campaign = LoreBridgeTest.campaign(engine, 1, null);
			RpgTools rpg = rpg(engine);
			// In the world, supplies are bought, not granted from nowhere.
			LoreBargainTest.rich(engine, campaign);
			ok(rpg.inventory("TRADE", campaign, op(),
					Map.of("character", "character:1", "kind", "BUY", "item", "Rations", "quantity", 2)));
			Map<String, Object> eaten = ok(rpg.character("RUNTIME_CHANGE", campaign, op(),
					Map.of("character", "character:1", "change", Map.of("kind", "USE_ITEM", "item", "Rations"))));
			assertEquals(true, eaten.get("consumed"));
			assertEquals((Long) 1L, engine.db().read(tx -> tx.count(
					"SELECT quantity FROM inventory_entry WHERE character_id = 1 AND content_ref = 'srd5e:item/rations'")));
			Map<?, ?> table = (Map<?, ?>) ((List<?>) ok(
					rpg.rules("SEARCH", campaign, null, Map.of("query", "lifestyle expenses"))).get("results"))
					.getFirst();
			assertEquals(Map.of("lifestyle", "Modest", "cost_cp", 100),
					((List<?>) ((Map<?, ?>) table.get("rows")).get("per_day")).get(3));

			String guest = creature(engine, campaign, "Guard", "Pell");
			ok(rpg.character("MEMBERSHIP", campaign, op(), Map.of("character", guest, "change", "GUEST_ADD")));
			String go = String.valueOf(LoreAnswerTest
					.now(LoreBridgeTest.tools(engine).world("VIEW", campaign, null, Map.of())).get("roads"));
			List<String> places = java.util.regex.Pattern.compile("location:\\d+").matcher(go).results()
					.map(java.util.regex.MatchResult::group).toList();
			engine.db().mutate(se.hirt.mcp.rpg.persistence.Database.Mutation.of("fixture", 1L, op(), "GM", null),
					tx -> {
						// The prisoner was taken somewhere other than where the party's record stands.
						tx.update("character", Ref.id(guest, Ref.CHARACTER),
								Map.of("location_id", Ref.id(places.get(1), Ref.LOCATION)));
						return Map.of();
					});
			Map<String, Object> trip = engine.world().move(op(), campaign, places.get(0), null, false, null, null);
			assertEquals(List.of("character:1", guest), trip.get("moved"), trip::toString);
		}
	}

	/**
	 * C10a, C10e, C11, D13, D14: Second Wind spends the Bonus Action; Speed 0 holds; a start
	 * without surprise is reminded; a player's death save waits for DEATH_SAVE; XP goes to who
	 * fought.
	 */
	@Test
	void aFightSpendsTheBonusActionWaitsForTheDeathSaveAndPaysWhoFought() throws Exception {
		try (Engine engine = engine(tempDb("pt4-fight"))) {
			String campaign = LoreBridgeTest.campaign(engine, 1, null);
			RpgTools rpg = rpg(engine);
			String hand = creature(engine, campaign, "Guard", "Dace");
			ok(rpg.character("MEMBERSHIP", campaign, op(), Map.of("character", hand, "change", "JOIN")));
			String wolf = creature(engine, campaign, "Wolf", "Grey");
			((ScriptedRollService) engine.roller()).queue(20, 1);
			Map<String, Object> start = ok(rpg.encounter("START", campaign, op(),
					Map.of("sides", map("party", List.of("character:1"), "wolves", List.of(wolf)), "options",
							Map.of("placements", List.of(Map.of("character", "character:1", "x_ft", 0, "y_ft", 0),
									Map.of("character", wolf, "x_ft", 5, "y_ft", 0))))));
			assertTrue(String.valueOf(start.get("approach")).startsWith("Surprise and a hidden approach"));
			String encounter = (String) start.get("encounter");
			Map<String, Object> wind = ok(rpg.character("RUNTIME_CHANGE", campaign, op(), Map.of("character",
					"character:1", "change", Map.of("kind", "USE_RESOURCE", "resource", "second_wind"))));
			assertEquals("BONUS_ACTION", wind.get("action_cost"));
			assertTrue(error(rpg.character("RUNTIME_CHANGE", campaign, op(),
					Map.of("character", "character:1", "change",
							Map.of("kind", "USE_RESOURCE", "resource", "second_wind"))))
					.get("message").toString().contains("Bonus Action for this turn has already been spent"));
			ok(rpg.character("RUNTIME_CHANGE", campaign, op(), Map.of("character", wolf, "change", Map.of("kind",
					"SPEED_ZERO", "duration", Map.of("until", "RESTORED"), "reason", "a hunting trap"))));
			ok(rpg.encounter("ACTION", campaign, op(),
					Map.of("encounter", encounter, "actor", "character:1", "action", Map.of("kind", "END_TURN"))));
			assertTrue(error(rpg.encounter("ACTION", campaign, op(),
					Map.of("encounter", encounter, "actor", wolf, "action",
							Map.of("kind", "MOVE", "x_ft", 10, "y_ft", 0))))
					.get("message").toString().contains("Speed 0"));
			ok(rpg.character("RUNTIME_CHANGE", campaign, op(), Map.of("character", "character:1", "change",
					Map.of("kind", "DAMAGE", "amount", hp(engine, 1L), "reason", "the wolf's bite"))));
			Map<String, Object> passed = ok(rpg.encounter("ACTION", campaign, op(),
					Map.of("encounter", encounter, "actor", wolf, "action", Map.of("kind", "END_TURN"))));
			assertTrue(String.valueOf(passed.get("death_save_due")).contains("encounter:ACTION {kind: DEATH_SAVE}"),
					passed::toString);
			assertNull(passed.get("death_saves"), "not rolled before the player has had their say");

			((ScriptedRollService) engine.roller()).queue(15);
			Map<?, ?> save = (Map<?, ?>) ok(rpg.encounter("ACTION", campaign, op(),
					Map.of("encounter", encounter, "actor", "character:1", "action", Map.of("kind", "DEATH_SAVE"))))
					.get("death_save");
			assertEquals(List.of(15, 1), List.of(save.get("natural"), save.get("successes")));

			ok(rpg.character("RUNTIME_CHANGE", campaign, op(),
					Map.of("character", wolf, "change", Map.of("kind", "DAMAGE", "amount", 100, "reason", "a spear"))));
			ok(rpg.encounter("END", campaign, op(), Map.of("encounter", encounter, "outcome", "PARTY_VICTORY")));
			assertEquals(List.of(50L, 0L),
					engine.db()
							.read(tx -> List.of(tx.get("character", 1L).lng("xp"),
									tx.get("character", Ref.id(hand, Ref.CHARACTER)).lng("xp"))),
					"the hired hand was not there");
		}
	}

	private static int hp(Engine engine, long character) {
		return engine.db().read(tx -> tx.get("character", character).intOr("current_hp", 0));
	}

	private static String creature(Engine engine, String campaign, String creature, String name) {
		return (String) engine.runtime().materialize(op(), campaign, creature, name, null, null, null, null, false)
				.get("character");
	}

	private static String played(Engine engine) {
		String campaign = committedCampaign(engine);
		engine.sessions().bootstrap(op(), campaign, null);
		return campaign;
	}

	private static RpgTools rpg(Engine engine) {
		RpgTools tools = new RpgTools();
		tools.engine = engine;
		return tools;
	}

	private static Map<?, ?> example(ToolResponse response) {
		Map<?, ?> refused = error(response);
		return (Map<?, ?>) ((Map<?, ?>) ((Map<?, ?>) refused.get("details")).get("example")).get("params");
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
}
