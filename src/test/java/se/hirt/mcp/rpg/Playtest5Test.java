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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.dice.ScriptedRollService;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;

/**
 * The second batch from the fourth play-test: Ready, shove, finished characters, upkeep, previews.
 */
class Playtest5Test {

	/** Ready and the shove (SRD 5.2.1 "Ready", "Unarmed Strike"), on one board. */
	@Test
	void aReadiedAttackIsAReactionAndAShovePushesOrTopples() throws Exception {
		try (Engine engine = engine(tempDb("pt5-fight"))) {
			String campaign = played(engine), pc = "character:1";
			String guard = creature(engine, campaign, "Guard", "Pell"),
					wolf = creature(engine, campaign, "Wolf", "Grey");
			ScriptedRollService dice = (ScriptedRollService) engine.roller();
			dice.queue(20, 1, 1);
			String encounter = (String) engine.encounters()
					.start(op(), campaign, map("party", List.of(pc), "foes", List.of(guard, wolf)), null, null, null,
							null, null, map("placements", List.of(at(pc, 0), at(guard, 5), at(wolf, 15))))
					.get("encounter");
			Map<String, Object> ready = act(engine, campaign, encounter, pc, map("kind", "READY", "trigger",
					"when the guard draws steel", "readied", map("kind", "ATTACK", "target", guard)));
			assertEquals(true, ready.get("turn_advanced"), "Ready takes the Action");
			dice.queue(19);
			Map<String, Object> taken = act(engine, campaign, encounter, pc, map("kind", "READIED"));
			assertEquals(List.of("when the guard draws steel", "REACTION", true),
					List.of(taken.get("trigger"), taken.get("action_cost"), taken.get("hit")), taken::toString);
			assertThrows(RpgException.class, () -> act(engine, campaign, encounter, pc, map("kind", "READIED")));
			toPlayer(engine, campaign, encounter);

			dice.queue(1);
			Map<String, Object> prone = act(engine, campaign, encounter, pc,
					map("kind", "ATTACK", "target", guard, "shove", "PRONE"));
			assertEquals(List.of(false, true, "STR", 8),
					List.of(prone.get("saved"), prone.get("prone"), prone.get("save_ability"), prone.get("save_dc")),
					prone::toString);
			toPlayer(engine, campaign, encounter);
			dice.queue(1);
			assertEquals(true,
					act(engine, campaign, encounter, pc, map("kind", "ATTACK", "target", guard, "shove", "PUSH"))
							.get("pushed"));
			assertEquals(10.0, x(engine, guard), "pushed one square straight away");
			toPlayer(engine, campaign, encounter);
			act(engine, campaign, encounter, pc, map("kind", "MOVE", "x_ft", 5, "y_ft", 0));
			dice.queue(1);
			assertEquals(false,
					act(engine, campaign, encounter, pc, map("kind", "ATTACK", "target", guard, "shove", "PUSH"))
							.get("pushed"),
					"the wolf stands behind");
			assertEquals(10.0, x(engine, guard));

			toPlayer(engine, campaign, encounter);
			act(engine, campaign, encounter, pc, map("kind", "READY", "trigger", "if the wolf moves", "readied",
					map("kind", "MOVE", "x_ft", 0, "y_ft", 0)));
			toPlayer(engine, campaign, encounter);
			assertThrows(RpgException.class, () -> act(engine, campaign, encounter, pc, map("kind", "READIED")),
					"lost at the start of the next turn");
		}
	}

	/**
	 * Massive damage (SRD 5.2.1 "Instant Death"): a remainder equal to the maximum kills, on both
	 * paths.
	 */
	@Test
	void damageLeftOverEqualToTheMaximumKillsByAttackOrRuntimeChange() throws Exception {
		try (Engine engine = engine(tempDb("pt5-massive"))) {
			String campaign = played(engine), pc = "character:1";
			assertEquals(7, hp(engine, pc));
			assertEquals("DYING", damage(engine, campaign, 13).get("life_state"), "a remainder of 6 is not 7");
			engine.runtime().applyRuntimeChange(op(), campaign, pc, map("kind", "HEAL", "amount", 7));
			assertEquals(true, damage(engine, campaign, 14).get("massive_damage"));
			engine.db().mutate(se.hirt.mcp.rpg.persistence.Database.Mutation.of("fixture", 1L, op(), "GM", null),
					tx -> {
						tx.update("character", 1L, Map.of("life_state", "ALIVE", "current_hp", 7));
						return Map.of();
					});
			String ogre = creature(engine, campaign, "Ogre", "Brute");
			ScriptedRollService dice = (ScriptedRollService) engine.roller();
			dice.queue(1, 20);
			String encounter = (String) engine.encounters()
					.start(op(), campaign, map("party", List.of(pc), "foes", List.of(ogre)), null, null, null, null,
							null, map("placements", List.of(at(pc, 0), at(ogre, 5))))
					.get("encounter");
			dice.queue(15, 5, 5);
			Map<String, Object> hit = act(engine, campaign, encounter, ogre, map("kind", "ATTACK", "target", pc));
			assertEquals(List.of(14, true), List.of(hit.get("damage"), hit.get("massive_damage")), hit::toString);
		}
	}

	/**
	 * A Fighter's draft owes its Fighting Style and Weapon Mastery; they are offered and required.
	 */
	@Test
	void aFighterDraftIsOfferedAndRequiredItsStyleAndMastery() throws Exception {
		try (Engine engine = engine(tempDb("pt5-fighter"))) {
			String campaign = (String) engine.campaigns().create(op(), null, "srd5e").get("campaign");
			engine.campaigns().updateSetup(op(), campaign, null, map("player_age", 40));
			String pc = (String) engine.characters()
					.createDraft(op(), campaign,
							map("species", "Dwarf", "class", "Fighter", "name", "Bram", "ability_scores",
									map("STR", 15, "CON", 14, "DEX", 13, "WIS", 12, "INT", 10, "CHA", 8), "background",
									"Criminal", "background_ability_scores", map("DEX", 2, "CON", 1), "skills",
									List.of("Athletics", "Perception")),
							true)
					.get("character");
			String violations = engine.characters().validateDraft(campaign, pc).get("violations").toString();
			assertTrue(violations.contains("fighting_style, rule=REQUIRED")
					&& violations.contains("weapon_mastery, rule=REQUIRED"), violations);
			engine.characters().updateDraft(op(), campaign, pc, null, map("personality", "Grim."));
			List<?> decisions = (List<?>) engine.characters().choices(campaign, "FEAT", pc).get("decisions");
			assertTrue(
					decisions.toString().contains("id=fighting_style") && decisions.toString().contains("Longsword"));
			engine.characters().updateDraft(op(), campaign, pc, null, map("fighting_style", "Great Weapon Fighting",
					"weapon_mastery", List.of("Longsword", "Greataxe", "Handaxe")));
			assertFalse(
					engine.characters().validateDraft(campaign, pc).get("violations").toString().contains("REQUIRED"));
		}
	}

	/**
	 * Bard 2 owes Expertise and has Jack of All Trades; a Barbarian rages for Advantage on Strength
	 * checks and Resistance, and Danger Sense gives Advantage on Dexterity saves; any character may
	 * be given Heroic Inspiration.
	 */
	@Test
	void levelTwoFeaturesAreChosenAndApplied() throws Exception {
		try (Engine engine = engine(tempDb("pt5-level2"))) {
			String campaign = played(engine);
			String bard = companion(engine, campaign, "Lyra",
					map("class", "Bard", "skills", List.of("Performance", "Persuasion", "Insight")));
			String barbarian = companion(engine, campaign, "Ulf", map("class", "Barbarian", "skills",
					List.of("Athletics", "Survival"), "weapon_mastery", List.of("Greataxe", "Handaxe")));
			engine.runtime().awardXp(op(), campaign, null, 300, "QUEST", "level 2");
			String t = (String) ((Map<?, ?>) engine.levelUps().begin(op(), campaign, bard).get("transaction"))
					.get("ref");
			assertTrue(engine.levelUps().validate(campaign, t).get("violations").toString()
					.contains("Bard gains Expertise in 2 skill proficiencies"));
			engine.levelUps().update(op(), campaign, t, null, map("expertise", List.of("Persuasion", "Insight")));
			engine.levelUps().commit(op(), campaign, t, null);
			assertEquals(4, check(engine, campaign, bard, "SKILL_CHECK", "Persuasion").get("proficiency_bonus"));
			assertEquals(1, check(engine, campaign, bard, "SKILL_CHECK", "Stealth").get("proficiency_bonus"),
					"Jack of All Trades: half of 2");
			String u = (String) ((Map<?, ?>) engine.levelUps().begin(op(), campaign, barbarian).get("transaction"))
					.get("ref");
			engine.levelUps().commit(op(), campaign, u, null);
			assertEquals("ADVANTAGE", check(engine, campaign, barbarian, "SAVING_THROW", "DEX").get("advantage"));
			assertEquals("NONE", check(engine, campaign, barbarian, "ABILITY_CHECK", "STR").get("advantage"));
			engine.runtime().applyRuntimeChange(op(), campaign, barbarian,
					map("kind", "USE_RESOURCE", "resource", "rage"));
			assertEquals("ADVANTAGE", check(engine, campaign, barbarian, "ABILITY_CHECK", "STR").get("advantage"));
			assertEquals(5,
					engine.runtime()
							.applyRuntimeChange(op(), campaign, barbarian,
									map("kind", "DAMAGE", "amount", 10, "damage_type", "slashing"))
							.get("damage"),
					"Resistance halves it");
			assertEquals(1,
					((Map<?, ?>) engine.runtime()
							.applyRuntimeChange(op(), campaign, barbarian,
									map("kind", "RESTORE_RESOURCE", "resource", "heroic_inspiration"))
							.get("resource")).get("current"));
		}
	}

	/** Upkeep that falls due unpaid is said in meta, and a preview says when the purse runs out. */
	@Test
	void unpaidUpkeepIsSaidInMetaAndInAPreview() throws Exception {
		try (Engine engine = engine(tempDb("pt5-upkeep"))) {
			String campaign = played(engine);
			String groom = creature(engine, campaign, "Guard", "Groom");
			long purse = engine.db().read(tx -> tx.get("character", 1L).lng("money_cp"));
			engine.cashFlows().define(op(), campaign, map("name", "Stabling", "from", "character:1", "to", groom,
					"amount", purse * 2 / 3 + " cp", "schedule", map("kind", "DAILY", "time", "20:00")));
			Map<?, ?> meta = (Map<?, ?>) engine.sessions().advanceTime(op(), campaign, 3 * 24 * 60, "three days")
					.get("meta");
			Map<?, ?> unpaid = (Map<?, ?>) ((List<?>) meta.get("unpaid")).getFirst();
			assertEquals(List.of("Stabling", "Groom", "Richard Greystone", 2L), List.of(unpaid.get("name"),
					unpaid.get("owed_to"), unpaid.get("owed_by"), ((Number) unpaid.get("unpaid_days")).longValue()));
			RpgTools rpg = new RpgTools();
			rpg.engine = engine;
			Map<?, ?> preview = (Map<?, ?>) Json.readMap(
					((TextContent) rpg.restTime("ADVANCE", campaign, null, Map.of("minutes", 24 * 60, "preview", true))
							.firstContent()).text())
					.get("result");
			assertEquals(true, preview.get("preview"));
			assertEquals(3, ((Number) ((Map<?, ?>) ((List<?>) preview.get("unpaid")).getFirst()).get("unpaid_days"))
					.intValue());
			// A preview asked by a string is refused before anything is done.
			Long before = engine.db().read(tx -> tx.get("character", 1L).lng("money_cp"));
			assertTrue(rpg.inventory("GIVE_MONEY", campaign, op(),
					Map.of("from", "character:1", "to", groom, "money", "1 cp", "preview", "true")).isError());
			assertEquals(before, engine.db().read(tx -> tx.get("character", 1L).lng("money_cp")));
		}
	}

	private static String companion(Engine engine, String campaign, String name, Map<String, Object> first) {
		String c = creature(engine, campaign, "Scout", name);
		engine.party().updateMembership(op(), campaign, c, "JOIN", "recruited");
		String t = (String) ((Map<?, ?>) engine.levelUps().begin(op(), campaign, c).get("transaction")).get("ref");
		engine.levelUps().update(op(), campaign, t, null, first);
		engine.levelUps().commit(op(), campaign, t, null);
		return c;
	}

	private static Map<String, Object> check(Engine engine, String campaign, String c, String kind, String what) {
		boolean skill = kind.equals("SKILL_CHECK");
		return engine.checks().resolveCheck(op(), campaign, c, kind, skill ? null : what, skill ? what : null, null,
				null, null);
	}

	private static Map<String, Object> damage(Engine engine, String campaign, int amount) {
		return engine.runtime().applyRuntimeChange(op(), campaign, "character:1",
				map("kind", "DAMAGE", "amount", amount, "reason", "a falling beam"));
	}

	private static void toPlayer(Engine engine, String campaign, String encounter) {
		for (int i = 0; i < 4; i++) {
			Map<?, ?> turn = (Map<?, ?>) engine.encounters().encounterState(campaign, encounter, 1, "GM").get("turn");
			if ("character:1".equals(turn.get("character"))) {
				return;
			}
			act(engine, campaign, encounter, (String) turn.get("character"), map("kind", "END_TURN"));
		}
	}

	private static Map<String, Object> act(
		Engine engine, String campaign, String encounter, String actor, Map<String, Object> action) {
		return engine.encounters().perform(op(), campaign, encounter, actor, action);
	}

	private static Map<String, Object> at(String character, int x) {
		return map("character", character, "x_ft", x, "y_ft", 0);
	}

	private static double x(Engine engine, String character) {
		return engine.db()
				.read(tx -> tx
						.queryOne("SELECT x_ft FROM map_actor WHERE character_id = ?", Ref.id(character, Ref.CHARACTER))
						.map(r -> ((Number) r.get("x_ft")).doubleValue()).orElseThrow());
	}

	private static int hp(Engine engine, String character) {
		return engine.db().read(tx -> tx.get("character", Ref.id(character, Ref.CHARACTER)).intOr("current_hp", 0));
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
}
