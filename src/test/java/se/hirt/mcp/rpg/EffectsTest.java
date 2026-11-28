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
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.rules.EffectRecords;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.TestCampaigns.map;
import static se.hirt.mcp.rpg.TestCampaigns.op;

/**
 * Effects as data (CODE-DESIGN-EFFECTS.md §5): the records of creatures and conditions decide the
 * roll, the rider and the Multiattack, and the attack says why and what is left as text.
 */
class EffectsTest {
	private static final String PC = "character:1";
	private static final List<String> WORLD_TABLE = List.of("Wolf", "Hyena", "Boar", "Brown Bear", "Giant Goat",
			"Giant Frog", "Crocodile", "Bandit", "Bandit Captain", "Guard", "Scout", "Tough", "Warrior Infantry",
			"Noble", "Commoner", "Guard Captain", "Priest Acolyte", "Giant Rat");

	/**
	 * "The bear makes one Bite attack and one Claw attack"; the Claw knocks a Large or smaller
	 * target Prone.
	 */
	@Test
	void theBearBitesThenClawsAndTheClawKnocksProne() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-bear"))) {
			Fight f = fight(engine, "Brown Bear", 5);
			engine.runtime().applyRuntimeChange(op(), f.campaign, PC,
					map("kind", "SET_TEMP_HP", "amount", 30, "reason", "a sturdy target"));
			f.dice.queue(15, 5);
			Map<String, Object> bite = f.attack(map("kind", "ATTACK", "target", PC));
			f.dice.queue(15, 2);
			Map<String, Object> claw = f.attack(map("kind", "ATTACK", "target", PC));
			assertEquals("Bite", bite.get("attack"));
			assertNull(bite.get("on_hit"), bite.toString());
			assertEquals("Claw", claw.get("attack"), claw.toString());
			assertEquals(Map.of("source", "Claw", "condition", "PRONE", "applied", true), claw.get("on_hit"),
					claw.toString());
			assertTrue(f.dice.exhausted());
		}
	}

	/**
	 * Prone (SRD 5.2.1): an attack roll against you has Advantage within 5 feet, else Disadvantage.
	 */
	@Test
	void aProneTargetGivesAdvantageWithinFiveFeetAndDisadvantageBeyond() throws Exception {
		for (int feet : List.of(5, 30)) {
			try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-prone-" + feet))) {
				Fight f = fight(engine, "Scout", feet);
				engine.runtime().applyRuntimeChange(op(), f.campaign, PC,
						map("kind", "ADD_CONDITION", "condition", "PRONE", "reason", "tripped"));
				f.dice.queue(4, 19, 3);
				Map<String, Object> shot = f
						.attack(map("kind", "ATTACK", "target", PC, "attack", feet == 5 ? "Shortsword" : "Longbow"));
				assertEquals(feet == 5 ? "ADVANTAGE" : "DISADVANTAGE", shot.get("advantage"));
				assertEquals(List.of(
						Map.of("source", "Prone", "effect", feet == 5 ? "adv" : "dis", "because", "target is prone ("
								+ f.name(PC) + "), attacker " + (feet == 5 ? "within" : "beyond") + " 5 feet")),
						shot.get("because"));
			}
		}
	}

	/**
	 * Every source of Advantage and of Disadvantage counts once: two of one and one of the other
	 * cancel.
	 */
	@Test
	void twoSourcesOfAdvantageAndOneOfDisadvantageGiveAStraightRoll() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-cancel"))) {
			Fight f = fight(engine, "Scout", 5);
			for (String condition : List.of("PRONE", "RESTRAINED")) {
				engine.runtime().applyRuntimeChange(op(), f.campaign, PC,
						map("kind", "ADD_CONDITION", "condition", condition, "reason", "fixture"));
			}
			engine.runtime().applyRuntimeChange(op(), f.campaign, f.creature,
					map("kind", "ADD_CONDITION", "condition", "POISONED", "reason", "fixture"));
			f.dice.queue(19, 3);
			Map<String, Object> cut = f.attack(map("kind", "ATTACK", "target", PC, "attack", "Shortsword"));
			assertEquals("NONE", cut.get("advantage"));
			assertTrue(m(cut.get("attack_roll")).get("expression").toString().startsWith("1d20"));
			assertEquals(List.of("Poisoned", "Prone", "Restrained"),
					list(cut.get("because")).stream().map(b -> b.get("source")).sorted().toList());
		}
	}

	/** Pack Tactics names the ally that grants it. */
	@Test
	void packTacticsSaysWhichAllyIsBesideTheTarget() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-pack"))) {
			Fight f = fight(engine, "Wolf", 5, "Wolf");
			f.dice.queue(3, 15, 4);
			Map<String, Object> bite = f.attack(map("kind", "ATTACK", "target", PC, "attack", "Bite"));
			assertEquals(Map.of("source", "Pack Tactics", "effect", "adv", "because", "Wolf 2 is beside the target"),
					list(bite.get("because")).get(0));
			assertNull(bite.get("unmodelled"), "both of the wolf's records are converted");
		}
	}

	/**
	 * Boar (SRD 5.2.1): "While Bloodied, the boar has Advantage on attack rolls"; the Gore's charge
	 * rider holds only after a charge.
	 */
	@Test
	void aBloodiedBoarAttacksWithAdvantageAndWithoutAChargeItsGoreIsPlain() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-boar"))) {
			Fight f = fight(engine, "Boar", 5);
			engine.runtime().applyRuntimeChange(op(), f.campaign, f.creature,
					map("kind", "DAMAGE", "amount", 7, "reason", "an earlier spear"));
			f.dice.queue(3, 15, 4);
			Map<String, Object> gore = f.attack(map("kind", "ATTACK", "target", PC, "attack", "Gore"));
			assertEquals("ADVANTAGE", gore.get("advantage"));
			assertEquals(Map.of("source", "Bloodied Fury", "effect", "adv", "because", "Boar 1 is Bloodied"),
					list(gore.get("because")).get(0));
			assertNull(gore.get("on_hit"), "the boar did not charge");
			assertNull(gore.get("unmodelled"));
		}
	}

	/**
	 * Giant Frog: the Bite grapples (escape DC 11); Amphibious is a flag and is not returned as
	 * text, Standing Leap has no record and is.
	 */
	@Test
	void aFlagIsNotTextAndAGrappleRiderCarriesItsEscapeDc() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-frog"))) {
			Fight f = fight(engine, "Giant Frog", 5);
			f.dice.queue(19, 3);
			Map<String, Object> bite = f.attack(map("kind", "ATTACK", "target", PC, "attack", "Bite"));
			assertEquals(Map.of("source", "Bite", "condition", "GRAPPLED", "applied", true), bite.get("on_hit"));
			List<?> unmodelled = (List<?>) bite.get("unmodelled");
			assertTrue(unmodelled.stream().anyMatch(u -> u.toString().startsWith("Giant Frog 1, Standing Leap:")));
			assertTrue(unmodelled.stream().noneMatch(u -> u.toString().contains("Amphibious")), unmodelled.toString());
			assertTrue(engine.characters().characterSheet(f.campaign, PC, "PLAY").toString().contains("escape DC 11"));
		}
	}

	/** Stunned (SRD 5.2.1): "You automatically fail Strength and Dexterity saving throws." */
	@Test
	void aStunnedCreatureFailsAStrengthSaveWhateverItRolls() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("effects-stunned"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			engine.runtime().applyRuntimeChange(op(), campaign, PC,
					map("kind", "ADD_CONDITION", "condition", "STUNNED", "reason", "fixture"));
			((ScriptedRollService) engine.roller()).queue(20);
			Map<String, Object> save = engine.checks().resolveCheck(op(), campaign, PC, "SAVING_THROW", "STR", null, 5,
					null, "test");
			assertEquals(false, save.get("success"));
			assertEquals(List.of(
					"Stunned: " + engine.characters().characterSheet(campaign, PC, "PLAY").get("name") + " is stunned"),
					save.get("automatic_failure"));
		}
	}

	/**
	 * The coverage counter (design §5): every record in the content parses; the counts by category
	 * and what is still text for the world's own table are printed for the report.
	 */
	@Test
	void everyRecordParsesAndTheCoverageIsCounted() throws Exception {
		var counts = new TreeMap<String, Integer>();
		var worldText = new TreeMap<String, List<String>>();
		for (Map<String, Object> e : entries("creatures.json")) {
			Map<String, Object> p = m(e.get("payload"));
			var text = new java.util.ArrayList<String>();
			for (Map<String, Object> t : list(p.get("traits"))) {
				var records = EffectRecords.records(t.get("effects"));
				String kind = records.isEmpty() ? "text"
						: records.stream().allMatch(r -> r instanceof EffectRecords.HasFlag) ? "flag only" : "enforced";
				counts.merge("trait " + kind, 1, Integer::sum);
				if (records.isEmpty())
					text.add(t.get("name").toString());
			}
			for (Map<String, Object> a : list(p.get("actions"))) {
				boolean attack = String.valueOf(a.get("kind")).endsWith("_ATTACK") && a.get("text") != null;
				if (attack) {
					boolean done = !EffectRecords.records(a.get("effects")).isEmpty();
					counts.merge("attack rider " + (done ? "enforced" : "text"), 1, Integer::sum);
					if (!done)
						text.add(a.get("name") + " (rider)");
				}
			}
			if (p.get("multiattack") instanceof Map<?, ?> multi) {
				counts.merge("multiattack " + (multi.get("attacks") != null ? "records" : "text"), 1, Integer::sum);
				if (multi.get("attacks") != null)
					assertEquals(multi.get("count"),
							list(multi.get("attacks")).stream().mapToInt(x -> ((Number) x.get("n")).intValue()).sum(),
							e.get("name") + ": count is the attacks'");
			}
			if (WORLD_TABLE.contains(e.get("name").toString()))
				worldText.put(e.get("name").toString(), text);
		}
		for (String file : List.of("rules.json", "masteries.json", "feats.json"))
			for (Map<String, Object> e : entries(file))
				if (!EffectRecords.records(m(e.get("payload")).get("effects")).isEmpty())
					counts.merge(file + " entries with records", 1, Integer::sum);
		System.out.println("EFFECT COVERAGE " + counts + "\nWORLD TABLE TEXT " + worldText);
		assertEquals(WORLD_TABLE.size(), worldText.size(), "every world-table creature is in the content");
		assertEquals(9, counts.get("rules.json entries with records"), "the nine conditions of design §4 step 5");
	}

	record Fight(Engine engine, String campaign, String encounter, String creature, ScriptedRollService dice) {
		Map<String, Object> attack(Map<String, Object> action) {
			return engine.encounters().perform(op(), campaign, encounter, creature, action, false);
		}

		String ally() {
			return "character:" + (Long.parseLong(creature.substring("character:".length())) + 1);
		}

		String conditions(String ref) {
			return String.valueOf(engine.characters().characterSheet(campaign, ref, "PLAY").get("conditions"));
		}

		String name(String ref) {
			return engine.characters().characterSheet(campaign, ref, "PLAY").get("name").toString();
		}
	}

	/**
	 * The party's first character against a creature (and an ally of it beside the target) at a
	 * distance.
	 */
	static Fight fight(Engine engine, String creature, int feet, String ... allies) throws Exception {
		String campaign = TestCampaigns.committedCampaign(engine);
		engine.sessions().bootstrap(op(), campaign, null);
		String foe = (String) engine.runtime()
				.materialize(op(), campaign, creature, creature + " 1", null, null, null, null, false).get("character");
		var foes = new java.util.ArrayList<>(List.of(foe));
		var placements = new java.util.ArrayList<>(
				List.of(map("character", PC, "x_ft", 0, "y_ft", 0), map("character", foe, "x_ft", feet, "y_ft", 0)));
		for (String ally : allies) {
			String a = (String) engine.runtime()
					.materialize(op(), campaign, ally, ally + " 2", null, null, null, null, false).get("character");
			foes.add(a);
			placements.add(map("character", a, "x_ft", 0, "y_ft", 5));
		}
		ScriptedRollService dice = (ScriptedRollService) engine.roller();
		dice.queue(1, 20);
		String encounter = (String) engine.encounters().start(op(), campaign, map("party", List.of(PC), "foes", foes),
				null, null, null, null, null, map("placements", placements)).get("encounter");
		return new Fight(engine, campaign, encounter, foe, dice);
	}

	private static List<Map<String, Object>> entries(String file) throws Exception {
		try (var in = EffectsTest.class.getResourceAsStream("/seed/srd5e/" + file)) {
			return list(Json.readMap(new String(in.readAllBytes(), StandardCharsets.UTF_8)).get("entries"));
		}
	}

	@SuppressWarnings("unchecked")
	static Map<String, Object> m(Object o) {
		return (Map<String, Object>) o;
	}

	@SuppressWarnings("unchecked")
	static List<Map<String, Object>> list(Object o) {
		return o == null ? List.of() : (List<Map<String, Object>>) o;
	}
}
