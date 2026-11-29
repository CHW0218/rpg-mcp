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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static se.hirt.mcp.rpg.TestCampaigns.committedCampaign;
import static se.hirt.mcp.rpg.TestCampaigns.engine;
import static se.hirt.mcp.rpg.TestCampaigns.levelUpOwed;
import static se.hirt.mcp.rpg.TestCampaigns.map;
import static se.hirt.mcp.rpg.TestCampaigns.meleeZones;
import static se.hirt.mcp.rpg.TestCampaigns.op;
import static se.hirt.mcp.rpg.TestCampaigns.tempDb;

/** SRD 5.2.1 class features of levels 1 to 3, read from the class definitions' {@code features}. */
class ClassFeaturesTest {

	/** The level 1 rows of each class's Features table (SRD 5.2.1 "Classes"). */
	private static final Map<String, List<String>> LEVEL_ONE = Map.ofEntries(
			Map.entry("Barbarian", List.of("Rage", "Unarmored Defense", "Weapon Mastery")),
			Map.entry("Bard", List.of("Bardic Inspiration", "Spellcasting")),
			Map.entry("Cleric", List.of("Spellcasting", "Divine Order")),
			Map.entry("Druid", List.of("Spellcasting", "Druidic", "Primal Order")),
			Map.entry("Fighter", List.of("Fighting Style", "Second Wind", "Weapon Mastery")),
			Map.entry("Monk", List.of("Martial Arts", "Unarmored Defense")),
			Map.entry("Paladin", List.of("Lay On Hands", "Spellcasting", "Weapon Mastery")),
			Map.entry("Ranger", List.of("Spellcasting", "Favored Enemy", "Weapon Mastery")),
			Map.entry("Rogue", List.of("Expertise", "Sneak Attack", "Thieves' Cant", "Weapon Mastery")),
			Map.entry("Sorcerer", List.of("Spellcasting", "Innate Sorcery")),
			Map.entry("Warlock", List.of("Eldritch Invocations", "Pact Magic")),
			Map.entry("Wizard", List.of("Spellcasting", "Ritual Adept", "Arcane Recovery")));

	/** Level 1 pools: Rages 2, Second Wind 2, Lay On Hands 5 x level, Favored Enemy 2, ... */
	private static final Map<String, Map<String, Integer>> POOLS = Map.of("Barbarian", Map.of("rage", 2), "Bard",
			Map.of("bardic_inspiration", 1), "Fighter", Map.of("second_wind", 2), "Paladin", Map.of("lay_on_hands", 5),
			"Ranger", Map.of("favored_enemy", 2), "Sorcerer", Map.of("innate_sorcery", 2), "Wizard",
			Map.of("arcane_recovery", 1));

	@SuppressWarnings("unchecked")
	private static Map<String, Object> m(Object o) {
		return (Map<String, Object>) o;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> list(Object o) {
		return (List<Map<String, Object>>) o;
	}

	/** A Scout companion taking its first class level, with the given extra level-up choices. */
	static String classed(Engine engine, String campaign, String cls, Map<String, Object> extra) {
		String npc = (String) engine.runtime()
				.materialize(op(), campaign, "Scout", cls + " Scout", null, null, null, null, false).get("character");
		Map<String, Object> skillChoices = m(
				engine.rules().resolve("CLASS", cls).orElseThrow().payload().get("skill_choices"));
		int count = ((Number) skillChoices.get("count")).intValue();
		List<String> skills = skillChoices.get("options") instanceof List<?> l
				? l.subList(0, count).stream().map(String::valueOf).toList()
				: List.of("Arcana", "History", "Insight").subList(0, count);
		String t = (String) m(engine.levelUps().begin(op(), campaign, npc).get("transaction")).get("ref");
		var choices = new java.util.LinkedHashMap<String, Object>(map("class", cls, "skills", skills));
		choices.putAll(extra);
		engine.levelUps().update(op(), campaign, t, null, choices);
		levelUpOwed(engine, campaign, t);
		engine.levelUps().commit(op(), campaign, t, null);
		return npc;
	}

	private static String fighter(Engine engine, String campaign, String style) {
		String f = classed(engine, campaign, "Fighter",
				map("fighting_style", style, "weapon_mastery", List.of("Battleaxe", "Greatsword", "Longsword")));
		engine.rest().override(op(), campaign, "SET_ABILITY_SCORE", f, map("ability", "STR", "score", 16), "test",
				null);
		engine.party().updateMembership(op(), campaign, f, "JOIN", "recruited");
		return f;
	}

	@Test
	void aLevelOneCharacterOfEachClassHasItsSrdFeaturesAndPoolsAndSearchFindsThem() throws Exception {
		try (Engine engine = engine(tempDb("features-l1"))) {
			String campaign = committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			for (var cls : LEVEL_ONE.entrySet()) {
				String npc = classed(engine, campaign, cls.getKey(), Map.of());
				Map<String, Object> sheet = engine.characters().characterSheet(campaign, npc, "FULL");
				List<Map<String, Object>> features = list(sheet.get("class_features"));
				assertEquals(cls.getValue(), features.stream().map(f -> f.get("name")).toList(), cls.getKey());
				List<Map<String, Object>> resources = list(sheet.getOrDefault("resources", List.of()));
				POOLS.getOrDefault(cls.getKey(), Map.of())
						.forEach((ref, max) -> assertTrue(
								resources.stream().anyMatch(r -> ref.equals(r.get("ref")) && max.equals(r.get("max"))),
								cls.getKey() + " " + ref + " " + resources));
			}
			List<Map<String, Object>> found = list(
					engine.content().search(null, "Second Wind", null, 10).get("results"));
			assertTrue(found.stream().anyMatch(r -> "srd5e:class/fighter".equals(r.get("ref"))), found.toString());
		}
	}

	/** SRD 5.2.1 "Defense": +1 to Armor Class while wearing Light, Medium or Heavy armor. */
	@Test
	void aFighterChoosesDefenseWhichRaisesArmorClassInArmor() throws Exception {
		try (Engine engine = engine(tempDb("features-defense"))) {
			String campaign = committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String f = fighter(engine, campaign, "Defense");
			Map<String, Object> choices = m(
					engine.characters().characterSheet(campaign, f, "FULL").get("class_choices"));
			assertEquals("Defense", choices.get("fighting_style"));
			assertEquals(List.of("Battleaxe (topple)", "Greatsword (graze)", "Longsword (sap)"),
					choices.get("weapon_mastery"));
			String mail = (String) m(((List<?>) engine.inventory()
					.grantLoot(op(), campaign, f, List.of(map("item", "Chain Mail")), null, "GM_GRANT", "armor")
					.get("granted")).getFirst()).get("entry");
			engine.inventory().equip(op(), campaign, f, mail, true);
			Map<String, Object> ac = m(engine.characters().characterSheet(campaign, f, "PLAY").get("armor_class"));
			assertEquals(17, ac.get("value"), "Chain Mail 16, +1 Defense: " + ac);
			assertEquals(1, ac.get("fighting_style_bonus"));
		}
	}

	/** SRD 5.2.1 "Second Wind": regain 1d10 + Fighter level; two uses, one back on a Short Rest. */
	@Test
	void secondWindHealsAndSpendsAUseAndAShortRestReturnsOne() throws Exception {
		try (Engine engine = engine(tempDb("features-second-wind"))) {
			ScriptedRollService dice = (ScriptedRollService) engine.roller();
			String campaign = committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String f = fighter(engine, campaign, "Defense");
			engine.runtime().applyRuntimeChange(op(), campaign, f, map("kind", "DAMAGE", "amount", 9));
			int before = ((Number) m(engine.characters().characterSheet(campaign, f, "PLAY").get("hp")).get("current"))
					.intValue();
			dice.queue(6);
			Map<String, Object> used = engine.runtime().applyRuntimeChange(op(), campaign, f,
					map("kind", "USE_RESOURCE", "resource", "second_wind"));
			assertEquals(1, m(used.get("resource")).get("current"));
			assertEquals(before + 6 + 1, m(used.get("hp")).get("current"), "1d10 (6) + Fighter level 1");
			engine.runtime().applyRuntimeChange(op(), campaign, f,
					map("kind", "USE_RESOURCE", "resource", "second_wind", "heal", false));
			engine.rest().rest(op(), campaign, "SHORT", null, null);
			List<Map<String, Object>> resources = list(
					engine.characters().characterSheet(campaign, f, "FULL").get("resources"));
			assertEquals(1, resources.stream().filter(r -> "second_wind".equals(r.get("ref"))).findFirst().orElseThrow()
					.get("current"), "one expended use back on a Short Rest");
		}
	}

	private static Map<String, Object> attackOgre(Engine engine, String weapon, int ... rolls) throws Exception {
		ScriptedRollService dice = (ScriptedRollService) engine.roller();
		String campaign = committedCampaign(engine);
		engine.sessions().bootstrap(op(), campaign, null);
		String f = fighter(engine, campaign, "Archery");
		engine.inventory().grantLoot(op(), campaign, f, List.of(map("item", weapon)), null, "GM_GRANT", "test");
		String ogre = (String) engine.runtime().materialize(op(), campaign, "Ogre", null, null, null, null, null, false)
				.get("character");
		dice.queue(20, 1);
		String encounter = (String) engine.encounters().start(op(), campaign,
				map("party", List.of(f), "foes", List.of(ogre)), null, meleeZones(f, ogre), null, null, null)
				.get("encounter");
		dice.queue(rolls);
		Map<String, Object> out = engine.encounters().perform(op(), campaign, encounter, f,
				map("kind", "ATTACK", "weapon", weapon, "target", ogre), false);
		assertTrue(dice.exhausted(), out.toString());
		out.put("ogre_conditions", engine.characters().characterSheet(campaign, ogre, "PLAY").get("conditions"));
		return out;
	}

	/**
	 * Topple: on a hit, a Constitution save against 8 + STR modifier (3) + Proficiency Bonus (2),
	 * or Prone.
	 */
	@Test
	void toppleKnocksTheTargetProneOnAFailedSave() throws Exception {
		try (Engine engine = engine(tempDb("features-topple"))) {
			Map<String, Object> out = attackOgre(engine, "Battleaxe", 15, 4, 5);
			assertEquals(Boolean.TRUE, out.get("hit"), out.toString());
			Map<String, Object> topple = m(out.get("mastery"));
			assertEquals(13, topple.get("save_dc"));
			assertEquals(Boolean.FALSE, topple.get("saved"), "5 + CON 3 = 8 fails DC 13");
			assertTrue(String.valueOf(out.get("ogre_conditions")).contains("PRONE"), out.toString());
		}
	}

	/**
	 * Graze: a miss still deals the attack's ability modifier (STR 3) as the weapon's damage type.
	 */
	@Test
	void grazeDealsTheAbilityModifierOnAMiss() throws Exception {
		try (Engine engine = engine(tempDb("features-graze"))) {
			Map<String, Object> out = attackOgre(engine, "Greatsword", 2);
			assertEquals(Boolean.FALSE, out.get("hit"), out.toString());
			assertEquals(Map.of("property", "graze", "damage", 3, "type", "slashing"), out.get("mastery"));
		}
	}
}
