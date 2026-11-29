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
import se.hirt.mcp.rpg.dice.ScriptedRollService;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.EffectsTest.fight;
import static se.hirt.mcp.rpg.EffectsTest.list;
import static se.hirt.mcp.rpg.EffectsTest.m;
import static se.hirt.mcp.rpg.TestCampaigns.map;
import static se.hirt.mcp.rpg.TestCampaigns.op;

/**
 * The patterns of creature traits, riders and masteries converted after the first effects work:
 * charges, conditions until the source's next turn, Magic Resistance, Agile, Slow, and condition
 * immunity against a rider.
 */
class EffectPatternsTest {
	private static final String PC = "character:1";

	/**
	 * Boar: "If the target is a Medium or smaller creature and the boar moved 20+ feet straight
	 * toward it immediately before the hit, the target takes an extra 3 (1d6) Piercing damage and
	 * has the Prone condition."
	 */
	@Test
	void aBoarThatChargedTwentyFeetStraightGoresForExtraDamageAndProne() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-charge"))) {
			EffectsTest.Fight f = fight(engine, "Boar", 25);
			engine.runtime().applyRuntimeChange(op(), f.campaign(), PC,
					map("kind", "SET_TEMP_HP", "amount", 30, "reason", "a sturdy target"));
			f.attack(map("kind", "MOVE", "x_ft", 5, "y_ft", 0));
			f.dice().queue(15, 3, 4);
			Map<String, Object> gore = f.attack(map("kind", "ATTACK", "target", PC, "attack", "Gore"));
			assertEquals(Map.of("source", "Gore", "dice", "1d6", "damage", 4, "type", "piercing", "qualified_by",
					"Boar 1 moved 20 feet straight toward " + f.name(PC), "condition", "PRONE", "applied", true),
					gore.get("on_hit"));
			assertEquals(4 + 4, gore.get("damage"), "Gore 1d6+1 and the charge's 1d6");
			assertNull(gore.get("unmodelled"));
		}
	}

	/** Giant Centipede: Poisoned "until the start of the centipede's next turn", and not longer. */
	@Test
	void aConditionUntilTheSourcesNextTurnEndsWhenThatTurnStarts() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-until"))) {
			EffectsTest.Fight f = fight(engine, "Giant Centipede", 5);
			f.dice().queue(19, 1);
			assertEquals(Map.of("source", "Bite", "condition", "POISONED", "applied", true),
					f.attack(map("kind", "ATTACK", "target", PC, "attack", "Bite")).get("on_hit"));
			f.attack(map("kind", "END_TURN"));
			assertTrue(f.conditions(PC).contains("POISONED"), "it lasts through the target's own turn");
			engine.encounters().perform(op(), f.campaign(), f.encounter(), PC, map("kind", "END_TURN"), false);
			assertFalse(f.conditions(PC).contains("POISONED"), "the centipede's turn has started");
		}
	}

	/** A creature's condition immunities (stat block) stop a rider's condition. */
	@Test
	void aRiderConditionIsRefusedByTheTargetsConditionImmunity() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-immune"))) {
			EffectsTest.Fight f = fight(engine, "Giant Centipede", 5, "Zombie");
			f.dice().queue(19, 1);
			Map<String, Object> on = m(
					f.attack(map("kind", "ATTACK", "target", f.ally(), "attack", "Bite")).get("on_hit"));
			assertEquals(false, on.get("applied"));
			assertEquals("immune to POISONED (stat block)", on.get("reason"));
		}
	}

	/** Magic Resistance: "Advantage on saving throws against spells". */
	@Test
	void magicResistanceGivesAdvantageOnASaveAgainstASpell() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-magic-resistance"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			engine.spells().prepare(op(), campaign, PC, null, List.of("Sleep"));
			String dryad = (String) engine.runtime()
					.materialize(op(), campaign, "Dryad", null, null, null, null, null, false).get("character");
			ScriptedRollService dice = (ScriptedRollService) engine.roller();
			dice.queue(20, 10);
			String encounter = (String) engine.encounters().start(op(), campaign,
					map("party", List.of(PC), "foes", List.of(dryad)), null, null, null, null, null).get("encounter");
			dice.queue(1, 15);
			Map<String, Object> target = list(engine.encounters()
					.perform(op(), campaign, encounter, PC,
							map("kind", "CAST", "spell", "Sleep", "targets", List.of(dryad)), true)
					.get("targets")).get(0);
			assertEquals(List.of("Magic Resistance: against a spell"), target.get("save_reasons"));
			assertEquals(List.of(15), m(target.get("save_roll")).get("dice"), "the higher of 1 and 15");
		}
	}

	/**
	 * Rat: "Agile. The rat doesn't provoke an Opportunity Attack when it moves out of an enemy's
	 * reach."
	 */
	@Test
	void anAgileCreatureLeavesReachWithoutAnOpportunityAttack() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-agile"))) {
			EffectsTest.Fight f = fight(engine, "Rat", 5);
			Map<String, Object> away = f.attack(map("kind", "MOVE", "x_ft", 20, "y_ft", 0));
			assertEquals(List.of(), away.get("opportunity_attacks"), away.toString());
		}
	}

	/**
	 * Slow: a hit that deals damage takes 10 feet of Speed until the start of the attacker's next
	 * turn.
	 */
	@Test
	void theSlowMasteryTakesTenFeetOfSpeedUntilTheAttackersNextTurn() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-slow"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String fighter = ClassFeaturesTest.classed(engine, campaign, "Fighter", map("fighting_style",
					"Great Weapon Fighting", "weapon_mastery", List.of("Club", "Battleaxe", "Greatsword")));
			engine.party().updateMembership(op(), campaign, fighter, "JOIN", "recruited");
			engine.inventory().grantLoot(op(), campaign, fighter, List.of(map("item", "Club")), null, "GM_GRANT", "t");
			String ogre = (String) engine.runtime()
					.materialize(op(), campaign, "Ogre", null, null, null, null, null, false).get("character");
			ScriptedRollService dice = (ScriptedRollService) engine.roller();
			dice.queue(20, 1);
			String encounter = (String) engine.encounters()
					.start(op(), campaign, map("party", List.of(fighter), "foes", List.of(ogre)), null,
							TestCampaigns.meleeZones(fighter, ogre), null, null, null)
					.get("encounter");
			dice.queue(19, 2);
			engine.encounters().perform(op(), campaign, encounter, fighter,
					map("kind", "ATTACK", "weapon", "Club", "target", ogre), false);
			assertEquals(30, engine.characters().characterSheet(campaign, ogre, "PLAY").get("speed"));
			engine.encounters().perform(op(), campaign, encounter, fighter, map("kind", "END_TURN"), false);
			engine.encounters().perform(op(), campaign, encounter, ogre, map("kind", "END_TURN"), false);
			assertEquals(40, engine.characters().characterSheet(campaign, ogre, "PLAY").get("speed"));
		}
	}

}
