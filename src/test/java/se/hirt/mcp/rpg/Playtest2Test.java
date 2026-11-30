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
import static se.hirt.mcp.rpg.TestCampaigns.map;
import static se.hirt.mcp.rpg.TestCampaigns.op;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import lore.bridge.Bridge;
import lore.bridge.Worlds;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.dice.ScriptedRollService;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.rules.Money;

/** Faults found by the second play-test (runs/playtest-2*.md; code design stage 7, part B). */
class Playtest2Test {

	@Test
	void aWorldJourneyStopsOnlyForSomethingAndGivesItsNightsRest() throws Exception {
		// A town with a neighbouring town whose road the world has nothing to say about, found by search.
		var found = LoreBridgeTest.find("a town with a quiet neighbouring town", 12, w -> Arrays.stream(w.provinces)
				.filter(t -> !t.wild() && t.owner != World.NONE).flatMap(t -> Arrays.stream(t.neighbors)
						.filter(n -> !w.provinces[n].wild() && Worlds.quiet(w, n)).mapToObj(n -> new int[] {t.id, n}))
				.findFirst().orElse(null));
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest2-road"))) {
			World w = found.world();
			String campaign = LoreBridgeTest.campaign(engine, found.seed(), w.provinces[found.it()[0]].name);
			LoreBridgeTest.advanceMonths(engine, campaign, found.months());
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			long here = engine.db().read(tx -> tx.get("campaign", cid).lng("current_location_id"));
			String quiet = LoreDeedTest.ref(engine, campaign, "p" + found.it()[1] + "/town");
			assertTrue(engine.db().read(tx -> Bridge.road(tx, cid, here, Ref.id(quiet, Ref.LOCATION))).isEmpty());
			String pc = "character:1";
			engine.runtime().applyRuntimeChange(op(), campaign, pc,
					map("kind", "DAMAGE", "amount", 3, "reason", "a fall before the road"));
			// Every risk check meets something.
			((ScriptedRollService) engine.roller()).queue(IntStream.generate(() -> 1).limit(400).toArray());

			Map<String, Object> trip = engine.world().move(op(), campaign, quiet, null, false, null, null);
			assertEquals(false, trip.get("interrupted"), trip::toString);
			assertEquals("COMPLETED", trip.get("status"));
			assertEquals((int) ((long) trip.get("elapsed_seconds") / 86400), trip.get("nights_rested"));
			Map<?, ?> hp = (Map<?, ?>) engine.characters().characterSheet(campaign, pc, "PLAY").get("hp");
			assertEquals(hp.get("max"), hp.get("current"), "a night on the road is a Long Rest");
		}
	}

	@Test
	void aFallenMemberIsCarriedAtHalfSpeedAndAStableOneIsNotCalledDying() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest2-carry"))) {
			String campaign = LoreBridgeTest.campaign(engine, 1, null);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			String pc = "character:1";
			engine.party().updateMembership(op(), campaign, guard(engine, campaign, "Dace"), "JOIN", "hired");
			int hp = (int) ((Map<?, ?>) engine.characters().characterSheet(campaign, pc, "PLAY").get("hp"))
					.get("current");
			engine.runtime().applyRuntimeChange(op(), campaign, pc,
					map("kind", "DAMAGE", "amount", hp, "reason", "a boar"));
			engine.runtime().applyRuntimeChange(op(), campaign, pc,
					map("kind", "STABILIZE", "reason", "a healer's kit"));
			String town = engine.db().read(tx -> "location:" + tx.queryOne(
					"SELECT location_id FROM lore_place WHERE campaign_id = ? AND place_key LIKE '%/town' AND location_id <> ? ORDER BY id",
					cid, tx.get("campaign", cid).lng("current_location_id")).orElseThrow().lng("location_id"));

			RpgException alone = assertThrows(RpgException.class,
					() -> engine.world().move(op(), campaign, town, List.of(pc), false, null, null));
			assertTrue(alone.getMessage().contains("cannot travel unaided while STABLE"), alone.getMessage());
			Map<String, Object> trip = engine.world().move(op(), campaign, town, null, false, null, null);
			long walked = ((List<?>) trip.get("route")).stream()
					.mapToLong(leg -> ((Number) ((Map<?, ?>) leg).get("minutes")).longValue() * 60).sum();
			assertEquals(2 * walked, trip.get("total_seconds"), trip::toString);
			assertTrue(String.valueOf(trip.get("carried"))
					.endsWith("carried by the others: the journey goes at half speed."));
		}
	}

	@Test
	void aWorldTradeIsAtTheLocalPriceUnlessNegotiated() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest2-trade"))) {
			String campaign = LoreBridgeTest.campaign(engine, 1, null);
			String pc = "character:1";
			LoreBargainTest.rich(engine, campaign);
			Map<String, String> sold = Map.of("arms and armour", "Spear", "mounts", "Mule", "tools and goods", "Tent");
			Map<?, ?> prices = (Map<?, ?>) LoreBridgeTest.view(engine, campaign, "market").get("prices");
			String category = sold.keySet().stream().sorted().filter(c -> !prices.get(c).toString().endsWith("(x1.0)"))
					.findFirst().orElseThrow(() -> new AssertionError(prices));
			double x = Double.parseDouble(prices.get(category).toString().replaceAll(".*\\(x([0-9.]+)\\)", "$1"));

			Map<String, Object> bought = engine.inventory().trade(op(), campaign, pc, "BUY", sold.get(category), null,
					null, null, null, null);
			assertEquals(x, bought.get("market_multiplier"));
			assertEquals(Money.format(Math.round(Money.parseCp(bought.get("list_price")) * x)),
					bought.get("price_paid"));
			// A price other than the list's is agreed with one of the world; one that costs them nothing needs no roll.
			String smith = (String) LoreDeedTest.act(engine, campaign, Map.of("deed", "meet", "to", "smith"))
					.get("character");
			Map<String, Object> haggled = engine.inventory().trade(op(), campaign, pc, "BUY", sold.get(category), null,
					null, smith, "40 gp", "an old friend's price");
			assertEquals("40 gp", haggled.get("price_paid"));
		}
	}

	@Test
	void aWageStopsWhenItsEarnerDiesOrLeaves() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest2-wages"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			engine.inventory().grantLoot(op(), campaign, "character:1", null, "20 gp", "QUEST", "pay");
			for (String name : List.of("Dace", "Pell")) {
				String hire = guard(engine, campaign, name);
				engine.party().updateMembership(op(), campaign, hire, "JOIN", "hired");
				engine.cashFlows().define(op(), campaign, map("name", name + "'s wage", "from", "character:1", "to",
						hire, "amount", "1 gp", "schedule", map("kind", "DAILY", "time", "20:00")));
			}
			engine.runtime().applyRuntimeChange(op(), campaign, "character:2",
					map("kind", "DAMAGE", "amount", 100, "reason", "a crossbow bolt"));
			engine.party().updateMembership(op(), campaign, "character:3", "DISMISS", "went home");
			Long purse = engine.db().read(tx -> tx.get("character", 1L).lng("money_cp"));

			List<?> runs = (List<?>) engine.sessions().advanceTime(op(), campaign, 2 * 24 * 60, "two days")
					.get("consequences");
			List<Map<?, ?>> wages = runs.stream().<Map<?, ?>> map(r -> (Map<?, ?>) r)
					.filter(r -> "CASH_FLOW".equals(r.get("type"))).toList();
			assertEquals(List.of("Dace is dead: the payment stops", "Pell has left the party: the payment stops"),
					wages.stream().map(r -> r.get("note")).toList(), wages::toString);
			assertTrue(wages.stream().allMatch(r -> Boolean.TRUE.equals(r.get("finished"))));
			assertEquals(purse, engine.db().read(tx -> tx.get("character", 1L).lng("money_cp")));
		}
	}

	@Test
	void aSearchOfSeveralWordsFindsEntriesHoldingAnyWhenNoneHoldsAll() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest2-search"))) {
			Map<String, Object> found = engine.content().search(null, "tough thug", "CREATURE", 5);
			assertEquals("srd5e:creature/tough", ((Map<?, ?>) ((List<?>) found.get("results")).getFirst()).get("ref"),
					found::toString);
			List<?> both = (List<?>) engine.content().search(null, "wolf dire", "CREATURE", 5).get("results");
			assertEquals("srd5e:creature/dire-wolf", ((Map<?, ?>) both.getFirst()).get("ref"));
			assertEquals(1, both.size(), "every word held, so no entry holding only one");
		}
	}

	@Test
	void aMovePassesAnAllyButEndsElsewhereAndARefusedMoveSaysWhy() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest2-move"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String ally = guard(engine, campaign, "Pell");
			String boar = guard(engine, campaign, "Boar");
			String other = guard(engine, campaign, "Other boar");
			((ScriptedRollService) engine.roller()).queue(20, 1, 1); // the party first
			String encounter = (String) engine.encounters().start(op(), campaign,
					map("party", List.of("character:1", ally), "boars", List.of(boar, other)), null, null, null, null,
					null,
					map("placements", List.of(map("character", "character:1", "x_ft", 0, "y_ft", 0),
							map("character", ally, "x_ft", 5, "y_ft", 0), map("character", boar, "x_ft", 5, "y_ft", 5),
							map("character", other, "x_ft", 0, "y_ft", 5))))
					.get("encounter");

			RpgException offGrid = assertThrows(RpgException.class, () -> move(engine, campaign, encounter, 12.5, 0));
			assertEquals("INVALID_ARGUMENT", offGrid.code().name(), offGrid.getMessage());
			assertThrows(RpgException.class, () -> move(engine, campaign, encounter, 5, 0), "not ended in the ally's");
			RpgException far = assertThrows(RpgException.class, () -> move(engine, campaign, encounter, 60, 0));
			assertTrue(far.getMessage().contains("costs 60 ft; Richard Greystone has 30 ft of movement left"),
					far.getMessage());
			Map<String, Object> moved = move(engine, campaign, encounter, 10, 0);
			assertEquals(List.of(10.0, 0.0), moved.get("position_ft"), moved::toString);
			assertEquals(10.0, moved.get("movement_cost_ft"), "an ally's space is not Difficult Terrain");
		}
	}

	@Test
	void aCreaturesTurnOfMoveAndAttackIsOneCall() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest2-turn"))) {
			String campaign = TestCampaigns.committedCampaign(engine);
			engine.sessions().bootstrap(op(), campaign, null);
			String boar = guard(engine, campaign, "Boar");
			((ScriptedRollService) engine.roller()).queue(1, 20); // the boar first
			String encounter = (String) engine.encounters()
					.start(op(), campaign, map("party", List.of("character:1"), "boars", List.of(boar)), null, null,
							null, null, null,
							map("placements", List.of(map("character", "character:1", "x_ft", 0, "y_ft", 0),
									map("character", boar, "x_ft", 20, "y_ft", 0))))
					.get("encounter");

			Map<String, Object> turn = engine.encounters().turn(op(), campaign, encounter, boar,
					List.of(map("kind", "MOVE", "x_ft", 5, "y_ft", 0),
							map("kind", "ATTACK", "target", "character:1", "attack", "Spear")),
					null);
			List<?> steps = (List<?>) turn.get("steps");
			assertEquals(2, steps.size(), turn::toString);
			assertEquals(List.of(5.0, 0.0), ((Map<?, ?>) steps.get(0)).get("position_ft"));
			assertEquals(true, ((Map<?, ?>) steps.get(1)).get("turn_advanced"), "the attack ends the turn");
		}
	}

	@Test
	void aSetupAnswerReturnsTheNextDecisionInFullAndRefusesUnknownExperienceKeys() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("playtest2-setup"))) {
			String campaign = (String) engine.campaigns().create(op(), null, null).get("campaign");
			RpgException unknown = assertThrows(RpgException.class, () -> engine.campaigns().updateSetup(op(), campaign,
					null, map("experience", map("authorship", "GUIDED", "romance", "PRESENT"))));
			assertTrue(
					unknown.getMessage()
							.contains("Unknown experience field 'romance'. Known: [authorship, "
									+ "excluded_themes, fantasy_style, relationship_focus, themes, tone]."),
					unknown.getMessage());

			Map<String, Object> answered = engine.campaigns().updateSetup(op(), campaign, null, map("player_age", 34));
			List<?> open = (List<?>) answered.get("decisions");
			Map<?, ?> next = (Map<?, ?>) open.getFirst(), later = (Map<?, ?>) open.get(1);
			assertEquals("content_profile", next.get("id"));
			assertNotNull(next.get("options"), "the decision to ask now comes whole");
			assertEquals(Set.of("id", "question"), later.keySet(), "a later one by id and question");
		}
	}

	private static Map<String, Object> move(Engine engine, String campaign, String encounter, double x, double y) {
		return engine.encounters().perform(op(), campaign, encounter, "character:1",
				map("kind", "MOVE", "x_ft", x, "y_ft", y), false);
	}

	private static String guard(Engine engine, String campaign, String name) {
		return (String) engine.runtime().materialize(op(), campaign, "Guard", name, null, null, null, null, false)
				.get("character");
	}
}
