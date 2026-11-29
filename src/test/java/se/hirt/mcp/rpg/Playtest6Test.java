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

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.dice.ScriptedRollService;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;

/** Completions of the second batch: Push mastery, Rage Damage, Tactical Mind said. */
class Playtest6Test {

	@Test
	void pushStopsAtTheFirstRefusedSquareRageAddsItsDamageAndTacticalMindIsSaid() throws Exception {
		try (Engine engine = engine(tempDb("pt6"))) {
			String campaign = committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String fighter = classed(engine, campaign, "Bram",
					map("class", "Fighter", "skills", List.of("Athletics", "Survival"), "fighting_style",
							"Great Weapon Fighting", "weapon_mastery", List.of("Warhammer", "Greataxe", "Handaxe")));
			String barbarian = classed(engine, campaign, "Ulf", map("class", "Barbarian", "skills",
					List.of("Athletics", "Survival"), "weapon_mastery", List.of("Greataxe", "Handaxe")));
			for (String c : List.of(fighter, barbarian)) {
				engine.inventory().grantLoot(op(), campaign, c,
						List.of(map("item", "Warhammer"), map("item", "Greataxe")), null, "QUEST", "arms");
			}
			String guard = creature(engine, campaign, "Guard", "Pell"),
					wolf = creature(engine, campaign, "Wolf", "Grey");
			ScriptedRollService dice = (ScriptedRollService) engine.roller();
			dice.queue(20, 19, 1, 1);
			String encounter = (String) engine.encounters()
					.start(op(), campaign, map("party", List.of(fighter, barbarian), "foes", List.of(guard, wolf)),
							null, null, null, null, null,
							map("placements",
									List.of(at(fighter, 0, 0), at(barbarian, 0, 5), at(guard, 5, 0), at(wolf, 15, 0))))
					.get("encounter");
			dice.queue(19, 1);
			Map<String, Object> hit = engine.encounters().perform(op(), campaign, encounter, fighter,
					map("kind", "ATTACK", "target", guard, "weapon", "Warhammer", "push", true));
			assertTrue(Json.write(hit).contains("pushed 5 ft"), hit::toString);
			assertEquals(10.0, x(engine, guard), "the wolf stops the second square");

			engine.runtime().applyRuntimeChange(op(), campaign, barbarian,
					map("kind", "USE_RESOURCE", "resource", "rage"));
			engine.encounters().perform(op(), campaign, encounter, barbarian,
					map("kind", "MOVE", "x_ft", 5, "y_ft", 5));
			dice.queue(19, 6);
			Map<String, Object> raging = engine.encounters().perform(op(), campaign, encounter, barbarian,
					map("kind", "ATTACK", "target", guard, "weapon", "Greataxe"));
			assertTrue(Json.write(raging).contains("\"feature\":\"Rage\""), raging::toString);

			engine.encounters().end(op(), campaign, encounter, "OTHER", "the brawl breaks up");
			engine.runtime().awardXp(op(), campaign, List.of(fighter), 300, "QUEST", "level 2");
			String t = (String) ((Map<?, ?>) engine.levelUps().begin(op(), campaign, fighter).get("transaction"))
					.get("ref");
			levelUpOwed(engine, campaign, t);
			engine.levelUps().commit(op(), campaign, t, null);
			dice.queue(2);
			Map<String, Object> failed = engine.checks().resolveCheck(op(), campaign, fighter, "ABILITY_CHECK", "STR",
					null, 30, null, null);
			assertTrue(String.valueOf(failed.get("unmodelled")).startsWith("[Tactical Mind: the player may expend"));
		}
	}

	private static String classed(Engine engine, String campaign, String name, Map<String, Object> first) {
		String c = creature(engine, campaign, "Scout", name);
		engine.party().updateMembership(op(), campaign, c, "JOIN", "recruited");
		String t = (String) ((Map<?, ?>) engine.levelUps().begin(op(), campaign, c).get("transaction")).get("ref");
		engine.levelUps().update(op(), campaign, t, null, first);
		engine.levelUps().commit(op(), campaign, t, null);
		return c;
	}

	private static Map<String, Object> at(String character, int x, int y) {
		return map("character", character, "x_ft", x, "y_ft", y);
	}

	private static double x(Engine engine, String character) {
		return engine.db()
				.read(tx -> tx
						.queryOne("SELECT x_ft FROM map_actor WHERE character_id = ?", Ref.id(character, Ref.CHARACTER))
						.map(r -> ((Number) r.get("x_ft")).doubleValue()).orElseThrow());
	}

	private static String creature(Engine engine, String campaign, String creature, String name) {
		return (String) engine.runtime().materialize(op(), campaign, creature, name, null, null, null, null, false)
				.get("character");
	}
}
