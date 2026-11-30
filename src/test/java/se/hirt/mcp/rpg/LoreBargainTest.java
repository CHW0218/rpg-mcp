package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.LoreWantsTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.List;
import java.util.Map;
import lore.bridge.Worlds;
import lore.strategic.model.TroubleKind;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.World;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * Code design kernel, A3 step 1 and A0 (INTERACTION.md 14 item 2): consent is the Influence rule;
 * terms are what is asked; an advance is paid ahead on the quest, and what is short is owed; a find
 * is an engine item, sold by the engine's trade.
 */
class LoreBargainTest {
	/** An engine whose next d20s are {@code rolls}. */
	private static Engine dice(String name, int ... rolls) throws Exception {
		return new Engine(tempDb(name), new se.hirt.mcp.rpg.dice.ScriptedRollService(42).queue(rolls), "test");
	}

	private static Map<?, ?> consent(Map<String, Object> result) {
		return (Map<?, ?>) result.get("consent");
	}

	@Test
	void consentShowsWhatItTouchesAndTheJudgmentIsHeldToTheFloor() throws Exception {
		LoreWantsTest.Reeves k = LoreWantsTest.Found.IT.it();
		try (Engine engine = engine(tempDb("lore-wants-suspicious"))) {
			String campaign = at(engine, k.suspicious());
			String id = id(k.suspicious(), light(k.suspicious()));
			Map<String, Object> lead = lead(engine, campaign, id);
			Map<?, ?> want = ((List<?>) view(engine, campaign, Map.of("of", "person", "role", "reeve")).get("wants"))
					.stream().map(x -> (Map<?, ?>) x).filter(x -> id.equals(x.get("id"))).findFirst().orElseThrow();
			assertEquals(List.of("2 of 5", lead.get("pay")), List.of(want.get("weight"), want.get("pay")));
			Map<String, Object> asked = act(engine, campaign,
					Map.of("deed", "promise", "to", "reeve", "what", id, "terms", "advance", "share", 50));
			int advance = n(lead.get("pay")) / 2;
			assertEquals(List.of(want.get("cause") + " (weighs 2)"), consent(asked).get("serves"));
			assertEquals(List.of(SUSPICIOUS + ", and the band is strangers here",
					"an advance of " + advance + " gp before the work is done"), consent(asked).get("worsens"));
			assertEquals(List.of("indifferent", "hesitant"),
					List.of(consent(asked).get("attitude"), consent(asked).get("leans")));
			assertTrue(((String) asked.get("did")).startsWith("nothing yet"), asked.toString());
		}
		try (Engine engine = engine(tempDb("lore-wants-proud"))) {
			String campaign = at(engine, k.proud());
			Trouble t = Troubles.of(k.proud()).stream().filter(x -> x.kind() != TroubleKind.FEUD).findFirst()
					.orElseThrow();
			int pay = n(lead(engine, campaign, id(k.proud(), t)).get("pay"));
			Map<String, Object> proud = act(engine, campaign, Map.of("deed", "promise", "to", "reeve", "what",
					id(k.proud(), t), "terms", "rate", "coin", pay + 1 + " gp", "judged", "willing"));
			assertEquals(List.of("no", "unwilling", List.of(PROUD), "a limit nothing moves: " + PROUD),
					List.of(consent(proud).get("answer"), consent(proud).get("judged"), consent(proud).get("limits"),
							consent(proud).get("why")));
		}
		try (Engine engine = dice("lore-wants-argued", 1)) {
			String campaign = at(engine, k.trusting());
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			String hash = Worlds.world(engine.db(), cid).log.hash();
			Map<String, Object> leave = Map.of("deed", "promise", "to", "reeve", "terms", "leave", "judged", "willing");
			Map<String, Object> previewed = ok(tools(engine).world("ACT", campaign, op(), map(leave, "preview", true)));
			// A hesitant one is a check: the preview stops where the die would be rolled.
			assertEquals(List.of(true, "1d20-1"),
					List.of(previewed.get("preview"), ((Map<?, ?>) previewed.get("would_roll")).get("dice")));
			assertEquals(hash, Worlds.world(engine.db(), cid).log.hash());
			Map<String, Object> failed = act(engine, campaign, leave);
			// The refusal in words that can be spoken, not "not again until" (CODE-DESIGN-POLISH 3).
			assertEquals(List.of("no", false, true), List.of(consent(failed).get("answer"),
					((Map<?, ?>) consent(failed).get("check")).get("success"),
					((String) consent(failed).get("why")).endsWith("has said no; may be asked again from " + engine.db()
							.read(tx -> se.hirt.mcp.rpg.session.Calendar.forCampaign(tx, cid)
									.dateOf((se.hirt.mcp.rpg.session.GameTime.currentSeq(tx, cid) / MINUTES_PER_DAY + 1)
											* MINUTES_PER_DAY)
									.get("display")))));
			assertTrue(((String) consent(act(engine, campaign, leave)).get("why"))
					.startsWith("has said no; may be asked again from "));
		}
	}

	@Test
	void anAdvanceOnWorkBrokenIsADebtAndCostsRegardByTheHoldersNature() throws Exception {
		LoreWantsTest.Reeves k = LoreWantsTest.Found.IT.it();
		try (Engine engine = engine(tempDb("lore-wants-dropped"))) {
			String campaign = at(engine, k.trusting());
			String id = id(k.trusting(), light(k.trusting())), realm = k.w().realm(k.trusting().owner).name;
			rich(engine, campaign);
			act(engine, campaign, Map.of("deed", "give", "to", "reeve", "coin", "1000 gp"));
			int advance = n(lead(engine, campaign, id).get("pay")) / 2;
			long purse = LoreBindTest.purse(engine, campaign);
			act(engine, campaign, Map.of("deed", "promise", "to", "reeve", "what", id, "terms", "advance", "share", 50,
					"judged", "willing"));
			assertEquals(purse + advance * 100L, LoreBindTest.purse(engine, campaign));
			act(engine, campaign, Map.of("deed", "promise", "to", "reeve", "what", id, "terms", "break"));
			List<String> rules = Worlds.rules(k.w(), k.trusting().id, "reeve");
			int cost = rules.contains("does not forgive a broken bargain") ? 15
					: rules.contains("lets a slight pass once") ? 5 : 10;
			// The broken word reaches the court by the road, and the advance goes back as its flow falls due.
			engine.sessions().advanceTime(op(), campaign, DAYS_PER_MONTH * MINUTES_PER_DAY, "a month");
			assertEquals(10 - cost, Worlds.standing(engine.db(), Ref.id(campaign, Ref.CAMPAIGN), realm));
			assertEquals(advance * 100L, LoreBindTest.paid(engine, "Advance back to "));
		}
	}

	@Test
	void anAdvanceIsPaidAheadAndAShortPaymentIsOwedUntilThePurseHoldsIt() throws Exception {
		LoreWantsTest.Reeves k = LoreWantsTest.Found.IT.it();
		try (Engine engine = engine(tempDb("lore-wants-advance"))) {
			String campaign = at(engine, k.trusting());
			String id = id(k.trusting(), light(k.trusting())), realm = k.w().realm(k.trusting().owner).name;
			rich(engine, campaign);
			act(engine, campaign, Map.of("deed", "give", "to", "reeve", "coin", "1000 gp"));
			int pay = n(lead(engine, campaign, id).get("pay")), advance = pay / 2;
			int treasury = treasury(engine, campaign, realm);
			long purse = LoreBindTest.purse(engine, campaign);
			Map<String, Object> agreed = act(engine, campaign, Map.of("deed", "promise", "to", "reeve", "what", id,
					"terms", "advance", "share", 50, "judged", "willing"));
			assertEquals(List.of("yes", List.of(TRUSTING), "friendly"), List.of(consent(agreed).get("answer"),
					consent(agreed).get("rules"), consent(agreed).get("attitude")));
			assertEquals(List.of(treasury - advance, purse + advance * 100L),
					List.of(treasury(engine, campaign, realm), LoreBindTest.purse(engine, campaign)));
			assertTrue(open(engine, campaign).stream().anyMatch(l -> l.endsWith(advance + " gp of it paid ahead")));

			go(engine, campaign, LoreBindTest.outside(engine, campaign, k.w(), k.trusting()));
			String done = rout(engine, campaign, id).getFirst();
			for (int left = treasury(engine, campaign, realm); left >= pay - advance; left = treasury(engine, campaign,
					realm)) {
				act(engine, campaign, Map.of("deed", "take", "to", "reeve", "by", "stealth", "coin",
						Math.min(500, left - (pay - advance) / 2) + " gp"));
			}
			int held = treasury(engine, campaign, realm), owed = pay - advance - held;
			go(engine, campaign, ref(engine, campaign, "p" + k.trusting().id + "/town"));
			Map<String, Object> told = act(engine, campaign, Map.of("deed", "tell", "to", "reeve", "what", done));
			assertEquals(List
					.of("The band was paid " + held + " gp by " + realm + " for " + id + ", short of " + owed + " gp."),
					told.get("then"));
			Map<?, ?> debt = ((List<?>) view(engine, campaign, Map.of("of", "person", "role", "reeve")).get("wants"))
					.stream().map(x -> (Map<?, ?>) x).filter(x -> "claim".equals(x.get("ends_by"))).findFirst()
					.orElseThrow();
			assertEquals(List.of(id, owed), List.of(debt.get("id"), n(debt.get("pay"))));
			Map<String, Object> paid = act(engine, campaign, Map.of("deed", "give", "to", "reeve", "coin", "1000 gp"));
			assertEquals(List.of("The band was paid " + owed + " gp by " + realm + " for " + id + "."),
					paid.get("then"));
			assertARebuildMatches(engine, campaign);
		}
	}

	/** The band given coin enough to give a realm a thousand gold pieces. */
	static void rich(Engine engine, String campaign) {
		long pc = Ref.id(LoreBindTest.pcRef(engine, campaign), Ref.CHARACTER);
		engine.db().mutate(se.hirt.mcp.rpg.persistence.Database.Mutation.of("rich", Ref.id(campaign, Ref.CAMPAIGN),
				op(), "GM", Map.of()), tx -> {
					tx.update("character", pc, Map.of("money_cp", 300_000L));
					return Map.of();
				});
	}

	private static List<String> open(Engine engine, String campaign) {
		return lines(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("open"));
	}

	@Test
	void aFindIsAnItemSoldByTheEnginesTradeAndWantedBackByItsOwners() throws Exception {
		var found = find("a battlefield and a site whose owners live, in towns", 6, w -> {
			Place field = site(w, (s, t) -> s.kind() == PlaceKind.BATTLEFIELD),
					owned = site(w, (s, t) -> s.kind() == PlaceKind.VAULT && t.claimant() != World.NONE
							&& w.armies.stream().noneMatch(a -> a.leader == t.claimant()));
			return field == null || owned == null ? null : new Place[] {field, owned};
		});
		World w = found.world();
		for (Place site : found.it()) {
			Worlds.Thing thing = Worlds.things(w, site).getFirst();
			String find = "e" + site.cause() + "-1", office = thing.buyer().equals("smith") ? "innkeeper" : "smith";
			try (Engine engine = dice("lore-wants-finds", 1)) {
				String campaign = campaign(engine, found.seed(), w.provinces[site.province()].name);
				advanceMonths(engine, campaign, found.months());
				String at = ref(engine, campaign, site.key());
				go(engine, campaign, at);
				Map<String, Object> took = act(engine, campaign, Map.of("deed", "take", "to", at, "how", "searched"));
				go(engine, campaign, ref(engine, campaign, "p" + site.province() + "/town"));
				assertTrue(
						open(engine, campaign).stream()
								.anyMatch(l -> l.startsWith("carries ")
										&& l.contains("(" + find + "); the " + thing.buyer() + " buys such things")),
						open(engine, campaign).toString() + took);
				Map<String, Object> no = act(engine, campaign,
						Map.of("deed", "give", "to", office, "what", find, "coin", "5 gp", "judged", "willing"));
				assertEquals(
						List.of("hesitant", "no", List.of("does not buy such things: the " + thing.buyer() + " does")),
						List.of(consent(no).get("judged"), consent(no).get("answer"), consent(no).get("worsens")));
				if (thing.claimant() != World.NONE) {
					Map<?, ?> wanted = ((List<?>) view(engine, campaign,
							Map.of("of", "person", "who", "person:" + thing.claimant())).get("wants")).stream()
							.map(x -> (Map<?, ?>) x).filter(x -> "bring".equals(x.get("ends_by"))).findFirst()
							.orElseThrow();
					assertEquals(List.of("standing", "2 of 5"), List.of(wanted.get("kind"), wanted.get("weight")));
					assertTrue(((String) wanted.get("id")).endsWith(":bring-" + find), wanted.toString());
				}
				long purse = LoreBindTest.purse(engine, campaign);
				Map<String, Object> sold = act(engine, campaign,
						Map.of("deed", "give", "to", thing.buyer(), "what", find, "judged", "willing"));
				assertTrue(LoreBindTest.purse(engine, campaign) > purse, sold.toString() + no);
				assertEquals("sold", sold.get("did"));
			}
		}
	}

	/** The first site in a town whose first thing fits. */
	private static Place site(World w, java.util.function.BiPredicate<Place, Worlds.Thing> fits) {
		return Arrays.stream(w.provinces).filter(p -> !p.wild() && p.owner != World.NONE)
				.flatMap(p -> Ground.places(w, p.id).stream())
				.filter(s -> s.cause() != World.NONE
						&& List.of(PlaceKind.BATTLEFIELD, PlaceKind.VAULT, PlaceKind.FALLEN_COURT, PlaceKind.RUIN)
								.contains(s.kind())
						&& !Worlds.things(w, s).isEmpty() && fits.test(s, Worlds.things(w, s).getFirst()))
				.findFirst().orElse(null);
	}
}
