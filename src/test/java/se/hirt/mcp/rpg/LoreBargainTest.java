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
 * Code design wants, sections 4 and 6: a bargain is a sum of reasons; an advance and a debt are
 * paid by deeds.
 */
class LoreBargainTest {
	@Test
	void aBargainIsASumOfReasonsOnTheWantThePanelAndTheLeadShow() throws Exception {
		LoreWantsTest.Reeves k = LoreWantsTest.Found.IT.it();
		try (Engine engine = engine(tempDb("lore-wants-suspicious"))) {
			String campaign = at(engine, k.suspicious());
			String id = id(k.suspicious(), light(k.suspicious())), realm = k.w().realm(k.suspicious().owner).name;
			Map<String, Object> lead = lead(engine, campaign, id);
			Map<?, ?> want = ((List<?>) view(engine, campaign, Map.of("of", "person", "role", "reeve")).get("wants"))
					.stream().map(x -> (Map<?, ?>) x).filter(x -> id.equals(x.get("id"))).findFirst().orElseThrow();
			assertEquals(List.of(2, lead.get("pay")), List.of(want.get("weight"), want.get("pay")));
			act(engine, campaign, Map.of("deed", "take", "lead", id));
			Map<String, Object> asked = act(engine, campaign,
					Map.of("deed", "propose", "to", "reeve", "lead", id, "terms", "advance", "share", 50));
			int advance = (int) lead.get("pay") / 2;
			assertEquals(
					Map.of("lead", id, "answer", "no", "sum", -3, "turn",
							"the band standing at 10 or better with " + realm, "reasons", List.of("+2 needs it",
									"-2 an advance of " + advance + " gp before the work is done", "-3 " + SUSPICIOUS)),
					pick(asked, "lead", "answer", "sum", "turn", "reasons"));
		}
		try (Engine engine = engine(tempDb("lore-wants-proud"))) {
			String campaign = at(engine, k.proud());
			Trouble t = Troubles.of(k.proud()).stream().filter(x -> x.kind() != TroubleKind.FEUD).findFirst()
					.orElseThrow();
			int pay = (int) lead(engine, campaign, id(k.proud(), t)).get("pay");
			assertEquals(
					Map.of("answer", "no", "reasons", List.of(PROUD + ": the sum offered is the sum"), "turn",
							"asking other terms than a higher sum"),
					pick(act(engine, campaign, Map.of("deed", "propose", "to", "reeve", "lead", id(k.proud(), t),
							"terms", "rate", "coin", pay + 1)), "answer", "reasons", "turn"));
		}
		try (Engine engine = engine(tempDb("lore-wants-argued"))) {
			String campaign = at(engine, k.trusting());
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			String hash = Worlds.world(engine.db(), cid).log.hash();
			Map<String, Object> leave = Map.of("deed", "propose", "to", "reeve", "terms", "leave");
			Map<String, Object> previewed = ok(tools(engine).world("ACT", campaign, op(), map(leave, "preview", true)));
			assertEquals(List.of(true, "no", 0, List.of("0 does not know the band")), List.of(previewed.get("preview"),
					previewed.get("answer"), previewed.get("sum"), previewed.get("reasons")));
			assertEquals(List.of(hash, 0L), List.of(Worlds.world(engine.db(), cid).log.hash(), deeds(engine)));
			Map<String, Object> won = act(engine, campaign, map(leave, "check", "won"));
			assertEquals(
					List.of("yes", 1, List.of("0 does not know the band", "+1 was won over in argument"),
							"the world does not yet act on this: it is yours to honour"),
					List.of(won.get("answer"), won.get("sum"), won.get("reasons"), won.get("note")));
			String realm = k.w().realm(k.trusting().owner).name;
			assertTrue(open(engine, campaign).stream()
					.anyMatch(l -> l.startsWith("the band has leave to pass through " + realm + " until the end of ")));
		}
	}

	@Test
	void anAdvanceOnWorkDroppedIsOwedBackAndCostsRegardByTheHoldersNature() throws Exception {
		LoreWantsTest.Reeves k = LoreWantsTest.Found.IT.it();
		try (Engine engine = engine(tempDb("lore-wants-dropped"))) {
			String campaign = at(engine, k.trusting());
			String id = id(k.trusting(), light(k.trusting())), realm = k.w().realm(k.trusting().owner).name;
			act(engine, campaign, Map.of("deed", "pay", "realm", realm, "coin", 1000));
			int advance = (int) lead(engine, campaign, id).get("pay") / 2;
			String quest = (String) act(engine, campaign, Map.of("deed", "take", "lead", id)).get("quest");
			act(engine, campaign,
					Map.of("deed", "propose", "to", "reeve", "lead", id, "terms", "advance", "share", 50));
			engine.narrative().upsert(op(), campaign, "QUEST", quest, Map.of("status", "ABANDONED"), null);
			List<String> rules = Worlds.rules(k.w(), k.trusting().id, "reeve");
			int cost = rules.contains("does not forgive a broken bargain") ? 15
					: rules.contains("lets a slight pass once") ? 5 : 10;
			assertEquals(10 - cost, view(engine, campaign, Map.of("of", "realm", "ref", realm)).get("standing"));
			assertTrue(reeve(engine, campaign).contains(List.of(id, "gain", "claim", advance)));
			assertTrue(open(engine, campaign).stream().anyMatch(
					l -> l.startsWith("the band owes " + realm + " " + advance + " gp advanced for work it dropped")));
			int treasury = treasury(engine, campaign, realm);
			long purse = LoreBindTest.purse(engine, campaign);
			assertEquals(Map.of("gp", advance, "to", realm),
					act(engine, campaign, Map.of("deed", "claim", "quest", quest)).get("repaid"));
			assertEquals(List.of(treasury + advance, purse - advance * 100L, List.of()), List.of(
					treasury(engine, campaign, realm), LoreBindTest.purse(engine, campaign), reeve(engine, campaign)));
		}
	}

	private static List<String> open(Engine engine, String campaign) {
		return lines(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("open"));
	}

	/** The reeve's wants, each as its id, kind, end and pay. */
	private static List<List<Object>> reeve(Engine engine, String campaign) {
		return ((List<?>) view(engine, campaign, Map.of("of", "person", "role", "reeve")).get("wants")).stream()
				.map(x -> (Map<?, ?>) x).filter(x -> "claim".equals(x.get("ends_by")))
				.map(x -> List.<Object> of(x.get("id"), x.get("kind"), x.get("ends_by"), x.get("pay"))).toList();
	}

	@Test
	void anAdvanceIsPaidWhenAgreedAndAShortPaymentIsADebtClaimedLater() throws Exception {
		LoreWantsTest.Reeves k = LoreWantsTest.Found.IT.it();
		try (Engine engine = engine(tempDb("lore-wants-advance"))) {
			String campaign = at(engine, k.trusting());
			String id = id(k.trusting(), light(k.trusting())), realm = k.w().realm(k.trusting().owner).name;
			act(engine, campaign, Map.of("deed", "pay", "realm", realm, "coin", 1000));
			int pay = (int) lead(engine, campaign, id).get("pay"), advance = pay / 2;
			String quest = (String) act(engine, campaign, Map.of("deed", "take", "lead", id)).get("quest");
			int treasury = treasury(engine, campaign, realm);
			long purse = LoreBindTest.purse(engine, campaign);
			Map<String, Object> agreed = act(engine, campaign,
					Map.of("deed", "propose", "to", "reeve", "lead", id, "terms", "advance", "share", 50));
			assertEquals(Map.of("answer", "yes", "paid", Map.of("gp", advance, "from", realm), "reasons",
					List.of("+2 needs it", "-1 an advance of " + advance + " gp before the work is done: " + TRUSTING,
							"+1 thinks well of the band")),
					pick(agreed, "answer", "paid", "reasons"));
			assertEquals(List.of(treasury - advance, purse + advance * 100L),
					List.of(treasury(engine, campaign, realm), LoreBindTest.purse(engine, campaign)));
			assertTrue(lines(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("open"))
					.stream().anyMatch(l -> l.contains(advance + " gp of it paid in advance")));

			act(engine, campaign, Map.of("deed", "resolve", "quest", quest, "how", "fought"));
			for (int left = treasury(engine, campaign, realm); left >= pay - advance; left = treasury(engine, campaign,
					realm)) {
				act(engine, campaign, Map.of("seen", false, "deed", "rob", "realm", realm, "coin",
						Math.min(500, left - (pay - advance) / 2)));
			}
			int held = treasury(engine, campaign, realm), owed = pay - advance - held;
			assertEquals(Map.of("gp", held, "owed", pay - advance, "from", realm),
					act(engine, campaign, Map.of("deed", "claim", "quest", quest)).get("pay"));
			Map<?, ?> debt = ((List<?>) view(engine, campaign, Map.of("of", "person", "role", "reeve")).get("wants"))
					.stream().map(x -> (Map<?, ?>) x).filter(x -> "claim".equals(x.get("ends_by"))).findFirst()
					.orElseThrow();
			assertEquals(List.of(id, owed), List.of(debt.get("id"), debt.get("pay")));
			act(engine, campaign, Map.of("deed", "pay", "realm", realm, "coin", 1000));
			assertEquals(Map.of("gp", owed, "owed", owed, "from", realm),
					act(engine, campaign, Map.of("deed", "claim", "quest", quest)).get("pay"));
			assertTrue(
					refused(engine, campaign, Map.of("deed", "claim", "quest", quest)).startsWith("Nothing is owed"));
			assertARebuildMatches(engine, campaign);
		}
	}

	@Test
	void aFindIsSoldToTheOfficeThatBuysItAndIsWantedBackByItsOwners() throws Exception {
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
			try (Engine engine = engine(tempDb("lore-wants-finds"))) {
				String campaign = campaign(engine, found.seed(), w.provinces[site.province()].name);
				advanceMonths(engine, campaign, found.months());
				act(engine, campaign, Map.of("deed", "resolve", "lead",
						"delve:p" + site.province() + ":e" + site.cause(), "how", "searched"));
				assertTrue(lines(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("open"))
						.stream().anyMatch(l -> l.startsWith("carries ") && l
								.contains("(" + find + "), worth " + thing.worth() + " gp to the " + thing.buyer())));
				assertEquals("The " + office + " does not buy such things: the " + thing.buyer() + " does.",
						refused(engine, campaign, Map.of("deed", "sell", "find", find, "to", office)));
				if (thing.claimant() != World.NONE) {
					Map<?, ?> wanted = ((List<?>) view(engine, campaign,
							Map.of("of", "person", "who", "person:" + thing.claimant())).get("wants")).stream()
							.map(x -> (Map<?, ?>) x).filter(x -> "bring".equals(x.get("ends_by"))).findFirst()
							.orElseThrow();
					assertEquals(List.of("standing", 2), List.of(wanted.get("kind"), wanted.get("weight")));
					assertTrue(((String) wanted.get("id")).endsWith(":bring-" + find), wanted.toString());
				}
				List<String> rules = Worlds.rules(w, site.province(), thing.buyer());
				assertEquals(
						Map.of("gp", gives(thing.worth(), rules, 0), "from",
								"the town of " + w.provinces[site.province()].name),
						act(engine, campaign, Map.of("deed", "sell", "find", find, "to", thing.buyer())).get("pay"));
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
