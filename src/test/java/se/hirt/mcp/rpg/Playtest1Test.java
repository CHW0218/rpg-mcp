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

import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.dice.DiceExpression;
import se.hirt.mcp.rpg.dice.ScriptedRollService;
import se.hirt.mcp.rpg.protocol.ErrorCode;
import se.hirt.mcp.rpg.protocol.RpgException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.TestCampaigns.MASTERY;
import static se.hirt.mcp.rpg.TestCampaigns.map;
import static se.hirt.mcp.rpg.TestCampaigns.op;

/**
 * Faults found by the first sellsword play-test (runs/playtest-1-transcript.md): starting gear left
 * in the pack, a wolf's Pack Tactics and Bite rider, a thrown javelin refused for the wrong reason,
 * an explicit end_turn ignored, a quest key silently stored, and two errors that did not say what
 * was wanted.
 */
class Playtest1Test {

	@Test
	void aCommittedFighterWearsItsStartingArmourAndHoldsOneWeapon() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-gear"))) {
			String campaign = setup(engine);
			String pc = fighter(engine, campaign, "Hald", true);
			engine.characters().commitDraft(op(), campaign, pc, null);
			engine.campaigns().commitSetup(op(), campaign, null);

			Map<String, Object> sheet = engine.characters().characterSheet(campaign, pc, "PLAY");
			List<String> equipped = list(sheet.get("inventory")).stream()
					.filter(e -> Boolean.TRUE.equals(e.get("equipped"))).map(e -> (String) e.get("name")).toList();
			assertEquals(List.of("Chain Mail", "Greatsword"), equipped,
					"armour first, then the first weapon that fits");
			assertEquals(16, m(sheet.get("armor_class")).get("value"), "Chain Mail: AC 16, no Dexterity");
			assertNull(sheet.get("equipment_readiness"));
		}
	}

	@Test
	void aWolfBesideItsPackmateAttacksWithAdvantageAndItsBiteKnocksProne() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-wolves"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String pc = "character:1";
			String wolf = wolf(engine, campaign, "Grey Wolf 1");
			String packmate = wolf(engine, campaign, "Grey Wolf 2");
			ScriptedRollService dice = (ScriptedRollService) engine.roller();
			dice.queue(1, 20); // the wolves share one initiative roll
			String encounter = (String) engine.encounters()
					.start(op(), campaign, map("party", List.of(pc), "wolves", List.of(wolf, packmate)), null, null,
							null, null, null,
							map("placements",
									List.of(map("character", pc, "x_ft", 0, "y_ft", 0),
											map("character", wolf, "x_ft", 5, "y_ft", 0),
											map("character", packmate, "x_ft", 0, "y_ft", 5))))
					.get("encounter");
			// Attack 2d20kh1 (3, 15) and Bite damage 1d6+2 (4); the Prone rider has no save (SRD 5.2.1 "Wolf").
			dice.queue(3, 15, 4);
			Map<String, Object> bite = engine.encounters().perform(op(), campaign, encounter, wolf,
					map("kind", "ATTACK", "target", pc, "attack", "Bite"), false);

			assertEquals("ADVANTAGE", bite.get("advantage"));
			assertTrue(bite.get("advantage_reasons").toString().contains("Pack Tactics"), bite.toString());
			Map<String, Object> rider = m(bite.get("on_hit"));

			assertEquals(true, rider.get("applied"));
			assertEquals("PRONE", rider.get("condition"));
			assertTrue(engine.characters().characterSheet(campaign, pc, "PLAY").toString().contains("PRONE"));
			assertTrue(dice.exhausted());
		}
	}

	@Test
	void aJavelinIsThrownBesideAGreatswordButNotWithAWeaponAndShieldInHand() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-javelin"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String pc = "character:1";
			String greatsword = give(engine, campaign, pc, "Greatsword");
			String club = give(engine, campaign, pc, "Club");
			String shield = give(engine, campaign, pc, "Shield");
			engine.inventory().grantLoot(op(), campaign, pc, List.of(map("item", "Javelin")), null, "QUEST", null);
			engine.inventory().equip(op(), campaign, pc, club, true);
			engine.inventory().equip(op(), campaign, pc, shield, true);
			String wolf = wolf(engine, campaign, "Grey Wolf");
			ScriptedRollService dice = (ScriptedRollService) engine.roller();
			dice.queue(20, 1);
			String encounter = (String) engine.encounters()
					.start(op(), campaign, map("party", List.of(pc), "wolves", List.of(wolf)), null, null, null, null,
							null, map("placements", List.of(map("character", pc, "x_ft", 0, "y_ft", 0),
									map("character", wolf, "x_ft", 30, "y_ft", 0))))
					.get("encounter");

			RpgException refused = assertThrows(RpgException.class, () -> engine.encounters().perform(op(), campaign,
					encounter, pc, map("kind", "ATTACK", "target", wolf, "weapon", "Javelin", "thrown", true), false));
			assertTrue(refused.getMessage().contains("no free hand"), refused.getMessage());

			engine.inventory().equip(op(), campaign, pc, club, false);
			engine.inventory().equip(op(), campaign, pc, shield, false);
			engine.inventory().equip(op(), campaign, pc, greatsword, true);
			dice.queue(15, 3);
			Map<String, Object> thrown = engine.encounters().perform(op(), campaign, encounter, pc,
					map("kind", "ATTACK", "target", wolf, "weapon", "Javelin", "thrown", true), false);
			assertEquals("RANGED", thrown.get("attack_mode"));
			assertEquals(true, thrown.get("thrown"));
		}
	}

	private static String give(Engine engine, String campaign, String pc, String item) {
		engine.inventory().grantLoot(op(), campaign, pc, List.of(map("item", item)), null, "QUEST", null);
		return (String) list(engine.characters().characterSheet(campaign, pc, "PLAY").get("inventory")).stream()
				.filter(e -> item.equals(e.get("name"))).findFirst().orElseThrow().get("ref");
	}

	@Test
	void endTurnFalseWrittenInsideTheActionKeepsTheTurnOpen() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-disengage"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String pc = "character:1";
			String wolf = wolf(engine, campaign, "Grey Wolf");
			((ScriptedRollService) engine.roller()).queue(20, 1);
			String encounter = (String) engine.encounters()
					.start(op(), campaign, map("party", List.of(pc), "wolves", List.of(wolf)), null, null, null, null,
							null, map("placements", List.of(map("character", pc, "x_ft", 0, "y_ft", 0),
									map("character", wolf, "x_ft", 5, "y_ft", 0))))
					.get("encounter");
			Map<String, Object> disengaged = engine.encounters().perform(op(), campaign, encounter, pc,
					map("kind", "DISENGAGE", "end_turn", false));
			assertNotEquals(true, disengaged.get("turn_advanced"));
			assertEquals(pc, m(m(disengaged.get("state")).get("turn")).get("character"));
		}
	}

	@Test
	void anUnknownQuestKeyIsRefusedAndTheValidKeysAreNamed() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-quest"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			RpgException refused = assertThrows(RpgException.class, () -> engine.narrative().upsert(op(), campaign,
					"QUEST", null, map("title", "Delve the Ruins", "state", "ACTIVE"), "GM"));
			assertEquals(ErrorCode.INVALID_ARGUMENT, refused.code());
			assertTrue(refused.getMessage().contains("'state'") && refused.getMessage().contains("status"),
					refused.getMessage());
			Map<String, Object> quest = engine.narrative().upsert(op(), campaign, "QUEST", null,
					map("title", "Delve the Ruins", "summary", "salvage", "location", "location:1", "notes", "x"),
					"GM");
			assertEquals("salvage", quest.get("summary"));
		}
	}

	@Test
	void malformedDiceAndAPlaceNameSayWhatIsWanted() throws Exception {
		RpgException dice = assertThrows(RpgException.class, () -> DiceExpression.parse("4d6*10"));
		assertTrue(dice.getMessage().contains("NdS"), dice.getMessage());
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-move"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			RpgException move = assertThrows(RpgException.class,
					() -> engine.world().move(op(), campaign, "Fenlow", null, false, null, null));
			assertTrue(move.getMessage().contains("location:N") && move.getMessage().contains("world:VIEW"),
					move.getMessage());
		}
	}

	@Test
	void aReusedOperationIdNamesTheEarlierCallAndAsksForAFreshId() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-idempotency"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.narrative().upsert("op-setup-1", campaign, "QUEST", null, map("title", "First"), "GM");
			RpgException reused = assertThrows(RpgException.class,
					() -> engine.world().move("op-setup-1", campaign, "location:1", null, false, null, null));
			assertEquals(ErrorCode.IDEMPOTENCY_CONFLICT, reused.code());
			assertTrue(reused.getMessage().contains("narrative:UPSERT") && reused.getMessage().contains("fresh"),
					reused.getMessage());
		}
	}

	@Test
	void aCompanionDraftJoinsThePartyAtCommit() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-companion"))) {
			String campaign = setup(engine);
			String pc = fighter(engine, campaign, "Hald", true);
			String orla = fighter(engine, campaign, "Orla", false);
			engine.characters().commitDraft(op(), campaign, pc, null);
			engine.characters().commitDraft(op(), campaign, orla, null);
			engine.campaigns().commitSetup(op(), campaign, null);
			long id = se.hirt.mcp.rpg.protocol.Ref.id(orla, se.hirt.mcp.rpg.protocol.Ref.CHARACTER);
			assertEquals(1L, engine.db()
					.read(tx -> tx.count(
							"SELECT COUNT(*) FROM party_membership WHERE character_id = ? AND state = 'ACTIVE'", id))
					.longValue());
		}
	}

	@Test
	void daysOfTimeAndTravelAreNotableAndTheChapterRunsFromTheStartToNow() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-chapter"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String farhold = (String) engine.world()
					.materialize(op(), campaign, null, map("name", "Farhold", "kind", "SETTLEMENT"), "GM").get("ref");
			ScriptedRollService dice = (ScriptedRollService) engine.roller();
			for (int i = 0; i < 20; i++) {
				dice.queue(10000); // no road encounter in any interval
			}
			engine.world().move(op(), campaign, farhold, null, true, 2 * 24 * 60, "the road north");
			engine.sessions().advanceTime(op(), campaign, 3 * 24 * 60, "drilling in town");
			long cid = se.hirt.mcp.rpg.protocol.Ref.id(campaign, se.hirt.mcp.rpg.protocol.Ref.CAMPAIGN);
			assertEquals("NOTABLE", importance(engine, cid, "PARTY_MOVED"));
			assertEquals("NOTABLE", importance(engine, cid, "TIME_PASSED"));
			Object days = engine.db().read(tx -> tx
					.queryOne("SELECT payload_json FROM event WHERE campaign_id = ? AND type = 'TIME_PASSED'", cid)
					.orElseThrow().map("payload_json").get("days"));
			assertEquals(3L, ((Number) days).longValue());

			engine.sessions().advanceTime(op(), campaign, 90, "an hour and a half, nothing notable");
			Map<String, Object> suspended = engine.sessions().suspend(op(), campaign, "North to Farhold, then drill.");
			Map<String, Object> chapter = m(suspended.get("chapter"));
			String now = engine.db().read(tx -> se.hirt.mcp.rpg.session.GameTime
					.render(se.hirt.mcp.rpg.session.GameTime.currentSeq(tx, cid)));
			assertEquals("Day 1, 16:40 to " + now, chapter.get("covers"));
		}
	}

	private static String importance(Engine engine, long cid, String type) {
		return engine.db()
				.read(tx -> tx.queryOne(
						"SELECT importance FROM event WHERE campaign_id = ? AND type = ? ORDER BY id DESC LIMIT 1", cid,
						type).orElseThrow().str("importance"));
	}

	@Test
	void allowedOperationsComeOnlyWhenTheHarnessStateChangesAndOnBootstrapStateAndErrors() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest1-allowed"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			assertTrue(
					m(engine.sessions().bootstrap(op(), campaign, null).get("meta")).containsKey("allowed_operations"));
			Map<String, Object> unchanged = m(engine.narrative()
					.upsert(op(), campaign, "QUEST", null, map("title", "Same state"), "GM").get("meta"));
			assertEquals("EXPLORATION", unchanged.get("harness_state"));
			assertFalse(unchanged.containsKey("allowed_operations"));

			String wolf = wolf(engine, campaign, "Grey Wolf");
			((ScriptedRollService) engine.roller()).queue(20, 1);
			Map<String, Object> started = m(engine.encounters()
					.start(op(), campaign, map("party", List.of("character:1"), "wolves", List.of(wolf)), null, null,
							"A clearing", List.of("Survive"), null)
					.get("meta"));
			assertEquals("ENCOUNTER", started.get("harness_state"));
			assertTrue(list(started.get("allowed_operations")).contains("encounter:ACTION"));

			assertTrue(engine.campaigns().serverState(true, 10, null).containsKey("allowed_operations"));
			RpgException refused = assertThrows(RpgException.class,
					() -> engine.sessions().advanceTime(op(), campaign, 60, "mid-fight"));
			assertTrue(refused.details().containsKey("allowed_operations"), refused.details().toString());
		}
	}

	private static String setup(Engine engine) {
		String campaign = (String) engine.campaigns().create(op(), null, null).get("campaign");
		engine.campaigns().updateSetup(op(), campaign, null,
				map("content_profile", "PEGI_16", "experience", "SURPRISE_ME", "rules", Map.of(), "continuation",
						"CHECKPOINT", "party", "SURPRISE_ME", "adventure",
						map("premise", "x", "opening_location", "Gate", "immediate_goal", "y")));
		return campaign;
	}

	private static String fighter(Engine engine, String campaign, String name, boolean player) {
		return (String) engine.characters()
				.createDraft(op(), campaign,
						map("name", name, "species", "Human", "class", "Fighter", "fighting_style",
								"Great Weapon Fighting", "weapon_mastery", MASTERY, "ability_scores",
								map("STR", 15, "CON", 14, "DEX", 13, "WIS", 12, "INT", 10, "CHA", 8), "background",
								"Soldier", "background_ability_scores", map("STR", 2, "CON", 1), "background_tool",
								"srd5e:item/gaming-set-dice", "species_skill", "Insight", "origin_feat",
								map("feat", "Skilled", "proficiencies", List.of("Nature", "Medicine", "Survival")),
								"skills", List.of("Acrobatics", "History"), "personality", "x", "starting_equipment",
								"A", "background_equipment", "A"),
						player)
				.get("character");
	}

	private static String wolf(Engine engine, String campaign, String name) {
		return (String) engine.runtime().materialize(op(), campaign, "Wolf", name, null, null, null, null, false)
				.get("character");
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> m(Object o) {
		return (Map<String, Object>) o;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> list(Object o) {
		return (List<Map<String, Object>>) o;
	}
}
