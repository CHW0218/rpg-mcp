package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lore.bridge.Worlds;
import lore.ground.Ground;
import lore.strategic.model.Province;
import lore.strategic.model.TroubleKind;
import lore.strategic.troubles.Trouble;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.dice.ScriptedRollService;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.RpgException;

/**
 * CODE-DESIGN-POLISH section 2: one road (the engine's tools tell the world), no call carries its
 * own verdict, an order ends on what happened, money in the words people use.
 */
class LoreRoadTest {
	/** A capital whose realm pays its trouble (LoreBindTest's), with an engine of scripted d20s. */
	private record At(Engine engine, ScriptedRollService dice, String campaign) {
	}

	private static At at(String name) throws Exception {
		ScriptedRollService dice = new ScriptedRollService(42);
		Engine engine = new Engine(tempDb(name), dice, "test");
		return new At(engine, dice, LoreBindTest.at(engine));
	}

	private static Map<?, ?> consent(Map<String, Object> result) {
		return (Map<?, ?>) result.get("consent");
	}

	@Test
	void coinHandedByTheEnginesToolIsTheGiveTheDeedRecordsAndOnlyWhereBothAre() throws Exception {
		LoreBindTest.Bind k = LoreBindTest.Found.IT.it();
		String ledger;
		try (Engine engine = engine(tempDb("lore-road-deed"))) {
			String campaign = LoreBindTest.at(engine);
			LoreBargainTest.rich(engine, campaign);
			act(engine, campaign, Map.of("deed", "give", "to", "reeve", "coin", "1 gp 5 sp"));
			ledger = Worlds.ledger(engine.db(), 1);
		}
		try (Engine engine = engine(tempDb("lore-road-tool"))) {
			String campaign = LoreBindTest.at(engine);
			LoreBargainTest.rich(engine, campaign);
			String character = (String) act(engine, campaign, Map.of("deed", "meet", "to", "reeve")).get("character");
			engine.inventory().giveMoney(op(), campaign, LoreBindTest.pcRef(engine, campaign), character, "1 gp 5 sp",
					"a gift");
			assertEquals(ledger, Worlds.ledger(engine.db(), 1));
			assertTrue(ledger.contains(" gave 1 gp 5 sp to "), ledger);
			go(engine, campaign, ref(engine, campaign, "p" + k.away().id + "/town"));
			RpgException away = assertThrows(RpgException.class, () -> engine.inventory().giveMoney(op(), campaign,
					LoreBindTest.pcRef(engine, campaign), character, "1 gp", "a gift"));
			assertTrue(away.getMessage().contains(" is at " + k.town().name + ", "), away.getMessage());
		}
	}

	@Test
	void aPriceUnderTheListIsTheSellersToAgreeByTheDice() throws Exception {
		At a = at("lore-road-price");
		try (Engine engine = a.engine()) {
			String smith = (String) act(engine, a.campaign(), Map.of("deed", "meet", "to", "smith")).get("character");
			String pc = LoreBindTest.pcRef(engine, a.campaign());
			LoreBargainTest.rich(engine, a.campaign());
			assertThrows(RpgException.class, () -> engine.inventory().trade(op(), a.campaign(), pc, "BUY", "Longsword",
					null, 1, null, "1 gp", "haggled"));
			a.dice().queue(1);
			Map<String, Object> refused = engine.inventory().trade(op(), a.campaign(), pc, "BUY", "Longsword", null, 1,
					smith, "1 gp", "haggled");
			Map<?, ?> check = (Map<?, ?>) consent(refused).get("check");
			// The die and what it was against, said so (CODE-DESIGN-POLISH 3).
			assertEquals(List.of("no", true, true, false),
					List.of(consent(refused).get("answer"), ((String) check.get("rolled")).startsWith("[1] on the die"),
							((String) check.get("rolled")).contains(" against 15"), check.get("success")),
					refused::toString);
			engine.sessions().advanceTime(op(), a.campaign(), MINUTES_PER_DAY, "a day");
			a.dice().queue(20);
			Map<String, Object> bought = engine.inventory().trade(op(), a.campaign(), pc, "BUY", "Longsword", null, 1,
					smith, "1 gp", "haggled");
			assertEquals("1 gp", bought.get("price_paid"), bought::toString);
		}
	}

	@Test
	void oneOfTheWorldJoinsTheBandOnlyOnAHireThatStands() throws Exception {
		LoreBindTest.Bind k = LoreBindTest.Found.IT.it();
		String hand = Worlds.hands(k.w(), k.town().id).getLast().name();
		try (Engine engine = engine(tempDb("lore-road-join"))) {
			String campaign = LoreBindTest.at(engine);
			LoreBargainTest.rich(engine, campaign);
			String character = (String) act(engine, campaign, Map.of("deed", "meet", "to", hand)).get("character");
			RpgException refused = assertThrows(RpgException.class,
					() -> engine.party().updateMembership(op(), campaign, character, "JOIN", "joins"));
			assertTrue(refused.getMessage().endsWith(" has not been hired: one of the world joins the band on a wage "
					+ "they agreed to (world ACT promise, terms hire)."), refused.getMessage());
		}
	}

	@Test
	void coinComesFromWhatHoldsItAndAWageToOneOfTheWorldIsAPromise() throws Exception {
		try (Engine engine = engine(tempDb("lore-road-grant"))) {
			String campaign = LoreBindTest.at(engine);
			String pc = LoreBindTest.pcRef(engine, campaign);
			String reeve = (String) act(engine, campaign, Map.of("deed", "meet", "to", "reeve")).get("character");
			List<String> refused = List.of(
					assertThrows(RpgException.class,
							() -> engine.inventory().grantLoot(op(), campaign, pc, List.of(), "132 gp", "QUEST",
									"the pay was wrong"))
							.getMessage(),
					assertThrows(RpgException.class,
							() -> engine.cashFlows().define(op(), campaign,
									Map.of("name", "fee", "from", pc, "to", reeve, "amount", "1 gp", "schedule",
											Map.of("kind", "DAILY"))))
							.getMessage(),
					assertThrows(RpgException.class,
							() -> engine.cashFlows().update(op(), campaign, "cash_flow:1", Map.of("amount", "1 cp")))
							.getMessage());
			assertTrue(refused.get(0).startsWith("Coin and things come from what holds them: "), refused::toString);
			assertTrue(refused.get(1).startsWith("A wage or a payment to or from one of the world is a promise"));
			assertEquals(refused.get(1), refused.get(2));
		}
	}

	@Test
	void aLieIsWeighedByTheOneWhoHearsItAndADeedUnseenDoesNotNameTheBand() throws Exception {
		At a = at("lore-road-lie");
		try (Engine engine = a.engine()) {
			a.dice().queue(20);
			Map<String, Object> believed = act(engine, a.campaign(),
					Map.of("deed", "tell", "to", "reeve", "what", "the king's army is coming", "truth", false));
			a.dice().queue(1);
			Map<String, Object> doubted = act(engine, a.campaign(),
					Map.of("deed", "tell", "to", "reeve", "what", "the band is the king's own", "truth", false));
			assertEquals(List.of("said, and believed", "yes", true, "Deception"),
					List.of(believed.get("did"), consent(believed).get("answer"),
							((String) ((Map<?, ?>) consent(believed).get("check")).get("rolled")).startsWith("[20] "),
							((Map<?, ?>) consent(believed).get("check")).get("skill")));
			assertEquals(List.of("nothing came of it", "no", true),
					List.of(doubted.get("did"), consent(doubted).get("answer"),
							((String) ((Map<?, ?>) consent(doubted).get("check")).get("rolled")).startsWith("[1] ")));
			String done = lines(act(engine, a.campaign(),
					Map.of("deed", "harm", "to", LoreBindTest.Found.IT.it().town().name, "amount", 1, "seen", false))
					.get("events")).getFirst();
			assertTrue(done.contains(": Someone stirred up ") && !done.contains("Solo"), done);
		}
	}

	@Test
	void aFeudEndsWhenBothItsHeadsPromisePeaceAndIsPaidWhenTheReeveIsTold() throws Exception {
		var found = find("a town whose own realm pays to settle its feud", 60, w -> Arrays.stream(w.provinces)
				.filter(p -> !p.wild() && LoreBindTest.paid(w, p) != null
						&& LoreBindTest.paid(w, p).kind() == TroubleKind.FEUD && Worlds.heads(w, p.id).size() == 2)
				.findFirst().orElse(null));
		Province town = found.it();
		ScriptedRollService dice = new ScriptedRollService(42);
		try (Engine engine = new Engine(tempDb("lore-road-feud"), dice, "test")) {
			String campaign = campaign(engine, found.seed(), town.name);
			advanceMonths(engine, campaign, found.months());
			go(engine, campaign, LoreBindTest.outside(engine, campaign, found.world(), town));
			List<String> heads = Worlds.heads(found.world(), town.id);
			String houses = Worlds.foes(found.world(), town.id, LoreBindTest.paid(found.world(), town));
			assertNotEquals(houses.split(" against ")[0], houses.split(" against ")[1].split(";")[0], houses);
			assertEquals("a feud ends when each of its two heads has promised peace (terms: peace)", act(engine,
					campaign,
					Map.of("deed", "harm", "to", LoreBindTest.lead(town, LoreBindTest.paid(found.world(), town))))
					.get("because"));
			dice.queue(20, 20);
			Map<String, Object> first = act(engine, campaign,
					Map.of("deed", "promise", "to", heads.get(0), "terms", "peace", "judged", "willing"));
			Map<String, Object> second = act(engine, campaign,
					Map.of("deed", "promise", "to", heads.get(1), "terms", "peace", "judged", "willing"));
			assertEquals(List.of("promised peace", "ended: "
					+ Worlds.foes(found.world(), town.id, LoreBindTest.paid(found.world(), town)) + " of " + town.name),
					List.of(first.get("did"), second.get("did")));
			go(engine, campaign, ref(engine, campaign, "p" + town.id + "/town"));
			Map<String, Object> told = act(engine, campaign,
					Map.of("deed", "tell", "to", "reeve", "what", lines(second.get("events")).getFirst()));
			assertTrue(lines(told.get("then")).getFirst().startsWith("The band was paid "), told::toString);
		}
	}

	@Test
	void aDenEndsWhenItsFoesHaveFled() throws Exception {
		var found = find("a town whose own realm pays to end a den", 60, w -> Arrays.stream(w.provinces).filter(
				p -> !p.wild() && LoreBindTest.paid(w, p) != null && LoreBindTest.paid(w, p).kind() != TroubleKind.FEUD)
				.findFirst().orElse(null));
		Province town = found.it();
		Trouble t = LoreBindTest.paid(found.world(), town);
		try (Engine engine = engine(tempDb("lore-road-den"))) {
			String campaign = campaign(engine, found.seed(), town.name);
			advanceMonths(engine, campaign, found.months());
			String id = LoreBindTest.lead(town, t);
			go(engine, campaign, LoreBindTest.outside(engine, campaign, found.world(), town));
			rout(engine, campaign, id);
			assertFalse(leads(engine, campaign, 0).stream().anyMatch(l -> id.equals(l.get("id"))));
		}
	}

	@Test
	void aWageOfAnySumIsPaidEachDayForTheSwordsWithTheBand() throws Exception {
		var found = find("a town whose fort has no garrison and two hands to hire", 60,
				w -> Arrays.stream(w.provinces)
						.filter(p -> !p.wild() && p.fort > 0 && w.realm(p.owner) != null
								&& Ground.bands(w, p.id).stream().noneMatch(b -> b.realm() == p.owner)
								&& Worlds.hands(w, p.id).size() >= 3 && Worlds.hireable(w, p.id, 1, 300_000)
								&& Worlds.hireable(w, p.id, 2, 300_000))
						.findFirst().orElse(null));
		Province town = found.it();
		try (Engine engine = engine(tempDb("lore-road-wage"))) {
			String campaign = campaign(engine, found.seed(), town.name);
			advanceMonths(engine, campaign, found.months());
			LoreBargainTest.rich(engine, campaign);
			String wall = "arms:p" + town.id + ":wall";
			int posted = n(leads(engine, campaign, 0).stream().filter(l -> wall.equals(l.get("id"))).findFirst()
					.orElseThrow().get("pay"));
			Map<String, Object> asked = act(engine, campaign,
					Map.of("deed", "promise", "to", "captain", "what", wall, "terms", "rate", "coin", posted + " gp"));
			assertFalse(String.valueOf(consent(asked).get("worsens")).contains("in place of"), asked::toString);
			Map<String, Object> promised = act(engine, campaign, Map.of("deed", "promise", "to", "captain", "what",
					wall, "terms", "rate", "coin", "1 gp 5 sp", "judged", "willing"));
			assertTrue(((String) promised.get("terms")).startsWith("1 gp 5 sp a sword a day from "),
					promised::toString);
			for (int i = 1; i <= 2; i++) {
				act(engine, campaign, Map.of("deed", "promise", "to",
						Worlds.hands(found.world(), town.id).get(i).name(), "days", 7, "judged", "willing"));
			}
			engine.sessions().advanceTime(op(), campaign, 2 * MINUTES_PER_DAY, "two days on the wall");
			long paid = engine.db().read(tx -> tx.count("SELECT COALESCE(SUM(r.amount_cp), 0) FROM cash_flow_run r "
					+ "JOIN cash_flow f ON f.id = r.cash_flow_id WHERE json_extract(f.condition_json, '$.quest') = ? "
					+ "AND r.status = 'PAID'", promised.get("quest")));
			assertEquals(2 * 3 * 150, paid);
			// Work done is paid no longer (play-test 6): its wage ends with it.
			Worlds.done(engine.db(), se.hirt.mcp.rpg.protocol.Ref.id(campaign, "campaign"),
					(String) promised.get("quest"));
			engine.sessions().advanceTime(op(), campaign, 2 * MINUTES_PER_DAY, "two days after");
			assertEquals(paid,
					(long) engine.db()
							.read(tx -> tx.count(
									"SELECT COALESCE(SUM(r.amount_cp), 0) FROM "
											+ "cash_flow_run r JOIN cash_flow f ON f.id = r.cash_flow_id WHERE "
											+ "json_extract(f.condition_json, '$.quest') = ? AND r.status = 'PAID'",
									promised.get("quest"))));
		}
	}

	@Test
	void aRefusalsExampleKeepsALieALieAndALivingManIsNotAnsweredForAsDead() throws Exception {
		try (Engine engine = engine(tempDb("lore-road-faults"))) {
			String campaign = LoreBindTest.at(engine);
			ToolResponse r = tools(engine).world("ACT", campaign, op(),
					Map.of("deed", "tell", "to", "reeve", "what", "a lie", "truth", "false"));
			Map<?, ?> example = (Map<?, ?>) ((Map<?, ?>) Json.readMap(((TextContent) r.firstContent()).text())
					.get("error")).get("details");
			assertEquals(false, ((Map<?, ?>) ((Map<?, ?>) example.get("example")).get("params")).get("truth"));
		}
		var found = find("a name a dead person bore and two living bear elsewhere", 1,
				w -> w.persons.stream().filter(p -> !p.alive).map(p -> p.name)
						.filter(n -> Worlds.locals(w).values().stream().filter(n::equals).count()
								+ w.persons.stream().filter(p -> p.alive && p.name.equals(n)).count() >= 2)
						.findFirst().orElse(null));
		try (Engine engine = engine(tempDb("lore-road-namesakes"))) {
			String campaign = campaign(engine, found.seed(), null);
			advanceMonths(engine, campaign, found.months());
			ToolResponse r = tools(engine).world("ACT", campaign, op(),
					Map.of("deed", "tell", "to", found.it(), "what", "word"));
			String text = ((TextContent) r.firstContent()).text();
			assertFalse(text.contains(found.it() + " is dead"), text);
		}
	}
}
