package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lore.bridge.Worlds;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import lore.strategic.troubles.Troubles;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;

/**
 * Code design people: everyone who wants something is a person and hiring is a bargain; an answer
 * always points somewhere; nothing is handed over before the party could know it; and its faults.
 */
class LorePeopleTest {
	private static final long GP = 100;

	@Test
	void everyTownHasHandsByItsStateAndStrangersWithSixtyGoldCanHireInNineOfTen() throws Exception {
		int towns = 0, hireable = 0;
		for (long seed = 1; seed <= 10; seed++) {
			World w = fresh(seed, 0);
			for (Province p : w.provinces) {
				if (p.wild()) {
					continue;
				}
				List<Worlds.Hand> hands = Worlds.hands(w, p.id);
				assertTrue(hands.size() >= 2 && hands.size() <= 6 && hands.getFirst().cause()
						.equals("a rough hand of " + p.name + ", no soldier, who asks half a sellsword's wage"));
				assertTrue(
						List.of("srd5e:creature/commoner", "srd5e:creature/guard").contains(hands.getFirst().block()));
				towns++;
				hireable += IntStream.range(0, hands.size()).anyMatch(i -> Worlds.hireable(w, p.id, i, 60 * GP)) ? 1
						: 0;
			}
		}
		assertTrue(hireable * 10 > towns * 9, hireable + " of " + towns);
		var peace = find("a town whose realm made peace a year ago", 60,
				w -> Arrays.stream(w.provinces).filter(p -> !p.wild() && w.log.events().stream()
						.anyMatch(e -> e instanceof Event.Peace x && w.month - x.month() >= 6
								&& w.month - x.month() <= 18 && (x.winner() == p.owner || x.loser() == p.owner)))
						.findFirst().orElse(null));
		try (Engine engine = engine(tempDb("lore-people-levies"))) {
			String campaign = campaign(engine, peace.seed(), peace.it().name);
			advanceMonths(engine, campaign, peace.months());
			List<?> hands = (List<?>) view(engine, campaign, Map.of("of", "who", "role", "sellsword")).get("hands");
			// The cause, before its date (which the views give by the calendar).
			assertEquals(
					Worlds.hands(peace.world(), peace.it().id).stream().map(h -> h.cause().split(": ")[0]).toList(),
					hands.stream().map(
							h -> String.valueOf(((Map<?, ?>) ((Map<?, ?>) h).get("nature")).get("mark")).split(": ")[0])
							.toList());
			assertEquals(2,
					hands.stream()
							.filter(h -> "warrior-infantry".equals(((Map<?, ?>) h).get("is"))
									&& Json.write(h).contains("disbanded from the levy after the peace: "))
							.count(),
					hands::toString);
		}
	}

	/**
	 * A town with a hand who does not deal with strangers, needs the work and is no abler than the
	 * captain.
	 */
	private static Province wary(World w) {
		return Arrays.stream(w.provinces)
				.filter(p -> !p.wild() && p.owner != World.NONE
						&& Worlds.hands(w, p.id).stream().skip(1).anyMatch(LorePeopleTest::wary))
				.findFirst().orElse(null);
	}

	private static boolean wary(Worlds.Hand h) {
		return h.block().endsWith("/guard") && h.rules().contains(LoreWantsTest.SUSPICIOUS)
				&& !h.rules().contains(LoreWantsTest.TRUSTING);
	}

	@Test
	void aWaryHandRefusesStrangersTakesAWeekInHandAndLeavesUnpaid() throws Exception {
		var found = find("a wary hand", 12, LorePeopleTest::wary);
		Worlds.Hand hand = Worlds.hands(found.world(), found.it().id).stream().skip(1).filter(LorePeopleTest::wary)
				.findFirst().orElseThrow();
		String wage = Money.format(hand.asks());
		try (Engine engine = engine(tempDb("lore-people-hire"))) {
			String campaign = campaign(engine, found.seed(), found.it().name);
			advanceMonths(engine, campaign, found.months());
			Map<?, ?> asked = (Map<?, ?>) act(engine, campaign, Map.of("deed", "promise", "to", hand.name(), "days", 1))
					.get("consent");
			assertEquals(List.of(List.of(LoreWantsTest.SUSPICIOUS + ", and the band is strangers here"), "hesitant"),
					List.of(asked.get("worsens"), asked.get("leans")));
			long purse = LoreBindTest.purse(engine, campaign);
			Map<String, Object> hired = act(engine, campaign,
					Map.of("deed", "promise", "to", hand.name(), "days", 7, "judged", "willing"));
			assertEquals(List.of("yes", purse - 7 * hand.asks()),
					List.of(((Map<?, ?>) hired.get("consent")).get("answer"), LoreBindTest.purse(engine, campaign)));
			String flow = engine.db()
					.read(tx -> tx
							.queryOne("SELECT schedule_json, amount_json FROM cash_flow WHERE "
									+ "active = 1 AND to_ref = ?", hired.get("character"))
							.orElseThrow().asMap().toString());
			assertTrue(flow.contains("DAILY") && flow.contains("\"fixed_cp\":" + hand.asks()), flow);
			String pc = engine.db()
					.read(tx -> "character:"
							+ tx.queryOne("SELECT character_id FROM " + "player_control_assignment WHERE active = 1")
									.orElseThrow().lng("character_id"));
			engine.accounts().transfer(op(), campaign, pc, "WORLD", LoreBindTest.purse(engine, campaign) + " cp",
					"spent");
			int limit = hand.rules().contains("does not forgive a broken bargain") ? 2
					: hand.rules().contains("lets a slight pass once") ? 5 : 3;
			for (int day = 0; day < 7 + limit + 1; day++) {
				engine.sessions().advanceTime(op(), campaign, MINUTES_PER_DAY, "a day");
			}
			assertEquals("LEFT",
					engine.db()
							.read(tx -> tx
									.queryOne("SELECT state FROM party_membership WHERE " + "character_id = ?",
											Ref.id((String) hired.get("character"), Ref.CHARACTER))
									.orElseThrow().str("state")));
			Map<?, ?> owed = ((List<?>) view(engine, campaign, Map.of("of", "person", "who", hand.name())).get("wants"))
					.stream().map(x -> (Map<?, ?>) x).filter(x -> "claim".equals(x.get("ends_by"))).findFirst()
					.orElseThrow();
			assertEquals((int) (limit * hand.asks() / GP), n(owed.get("pay")));
		}
	}

	@Test
	void theMerchantAndTheHeadsOfAFeudAreMetAndHoldTheirWants() throws Exception {
		var found = find("a prosperous town in a feud with trade", 60,
				w -> Arrays.stream(w.provinces)
						.filter(p -> !p.wild() && p.owner != World.NONE && p.prosperity >= 5
								&& Troubles.of(p).stream().anyMatch(t -> t.kind() == TroubleKind.FEUD)
								&& Arrays.stream(p.neighbors)
										.anyMatch(n -> !w.provinces[n].wild() && w.provinces[n].prosperity >= 5))
						.findFirst().orElse(null));
		Province p = found.it();
		try (Engine engine = engine(tempDb("lore-people-houses"))) {
			String campaign = campaign(engine, found.seed(), p.name);
			advanceMonths(engine, campaign, found.months());
			Map<String, Object> merchant = view(engine, campaign, Map.of("of", "person", "role", "merchant"));
			assertTrue(((List<?>) merchant.get("wants")).stream()
					.allMatch(x -> "escort".equals(((Map<?, ?>) x).get("ends_by")))
					&& !((List<?>) merchant.get("wants")).isEmpty(), merchant.toString());
			Map<?, ?> feud = ((List<?>) view(engine, campaign, Map.of("of", "person", "role", "reeve")).get("wants"))
					.stream().map(x -> (Map<?, ?>) x).filter(x -> ((String) x.get("id")).endsWith("settle-feud"))
					.findFirst().orElseThrow();
			for (String head : ((String) feud.get("cause")).split(" between ")[1].split(": ")[0].split(", and ")) {
				String name = head.substring(0, head.indexOf(','));
				act(engine, campaign, Map.of("deed", "meet", "to", name));
				assertEquals(head.substring(name.length() + 2) + " of " + p.name,
						((Map<?, ?>) view(engine, campaign, Map.of("of", "person", "who", name)).get("who"))
								.get("office"));
			}
		}
	}

	/**
	 * A living person, or the newest dead ruler, whose name no one else bears and no realm's name
	 * holds.
	 */
	private static Person named(World w, java.util.function.Predicate<Person> fits) {
		return w.persons.reversed().stream()
				.filter(x -> fits.test(x) && w.persons.stream().filter(y -> y.name.equals(x.name)).count() == 1
						&& w.realms.stream().noneMatch(r -> r.name.toLowerCase().contains(x.name.toLowerCase())))
				.findFirst().orElse(null);
	}

	private static boolean said(World w, Person x, java.util.function.IntPredicate at) {
		return IntStream.range(0, w.log.size())
				.anyMatch(i -> ChronicleText.of(w, w.log.events().get(i)).contains(x.name) && at.test(i));
	}

	@Test
	void everyAnswerPointsAtAPersonATownADeathOrNothing() throws Exception {
		var found = find("the dead and the unsung", 1, w -> {
			Person dead = named(w,
					x -> !x.alive && w.log.events().stream()
							.anyMatch(e -> e instanceof Event.Succession s && s.ruler() == x.id)),
					unsung = named(w, x -> x.alive && !said(w, x, i -> true)
							&& w.living().stream().anyMatch(r -> r.kin.contains(x.id)));
			return dead == null || unsung == null ? null : new Person[] {dead, unsung};
		});
		// A realm risen last month, whose news has not come this far, though it has reached a nearer town: rare
		// (a new realm with a seat, a month old, and a town more than a month off), so five years are searched.
		var risen = find("a realm risen far away last month", 60,
				w -> w.living().stream().filter(r -> r.capital != World.NONE).flatMap(r -> {
					List<Integer> named = IntStream.range(0, w.log.size())
							.filter(i -> w.log.events().get(i).namedRealms().contains(r.id)).boxed().toList();
					return named.isEmpty() || w.log.events().get(named.getFirst()).month() != w.month - 1 ? null
							: Arrays.stream(w.provinces)
									.filter(p -> !p.wild() && p.owner != World.NONE
											&& named.stream().noneMatch(i -> arrived(w, i, p.id)))
									.map(p -> new int[] {p.id, r.id});
				}).findFirst().orElse(null));
		List<String> kinds = new ArrayList<>();
		try (Engine engine = engine(tempDb("lore-people-answers"))) {
			String campaign = campaign(engine, found.seed(), null);
			advanceMonths(engine, campaign, found.months());
			World w = found.world();
			Province here = w.provinces[province(w, town(engine, campaign))];
			for (String about : List.of(w.provinces[here.neighbors[0]].name, found.it()[0].name, found.it()[1].name)) {
				kinds.add((String) answer(engine, campaign, about).get("answer"));
			}
			assertTrue(((String) answer(engine, campaign, found.it()[0].name).get("says"))
					.matches("(\\d+ years ago|a year ago|this year) \\(year \\d+\\), .*"));
		}
		try (Engine engine = engine(tempDb("lore-people-go"))) {
			World w = risen.world();
			String campaign = campaign(engine, risen.seed(), w.provinces[risen.it()[0]].name);
			advanceMonths(engine, campaign, risen.months());
			Map<?, ?> go = answer(engine, campaign, w.realm(risen.it()[1]).name);
			kinds.add((String) go.get("answer"));
			assertEquals(Worlds.roads(w)[risen.it()[0]][province(w, (String) go.get("to"))], n(go.get("road")));
		}
		assertEquals(List.of("hearsay", "dead", "none", "go"), kinds);
	}

	private static Map<?, ?> answer(Engine engine, String campaign, String about) {
		Map<?, ?> answer = (Map<?, ?>) ((Map<?, ?>) view(engine, campaign,
				Map.of("of", "person", "role", "reeve", "about", about)).get("about")).get("answer");
		return answer;
	}

	@Test
	void newsAheadOfTheRoadIsPaidForOnce() throws Exception {
		var found = find("a ruler at a court that claims a neighbour", 24,
				w -> w.landed().stream().filter(r -> r.capital != World.NONE && Worlds.where(w, r.ruler) == r.capital
						&& r.treasury >= 3 * r.income
						&& r.claims.keySet().stream()
								.anyMatch(q -> w.provinces[q].owner != r.id
										&& Arrays.stream(w.provinces[r.capital].neighbors).anyMatch(n -> n == q)))
						.findFirst().orElse(null));
		Realm r = found.it();
		List<Integer> claimed = r.claims.keySet().stream().filter(x -> found.world().provinces[x].owner != r.id
				&& Arrays.stream(found.world().provinces[r.capital].neighbors).anyMatch(n -> n == x)).toList();
		try (Engine engine = engine(tempDb("lore-people-tell"))) {
			String campaign = campaign(engine, found.seed(), found.world().provinces[r.capital].name);
			advanceMonths(engine, campaign, found.months());
			Map<String, Object> tell = null, told = Map.of();
			long purse = LoreBindTest.purse(engine, campaign);
			// News of a claimed neighbour that the court wants and has not had.
			for (int q : claimed) {
				String line = lines(act(engine, campaign,
						Map.of("deed", "harm", "to", found.world().provinces[q].name, "amount", 5, "seen", false))
						.get("events")).getFirst();
				tell = Map.of("deed", "tell", "to", "person:" + r.ruler, "what", line);
				told = act(engine, campaign, tell);
				if (told.get("then") != null) {
					break;
				}
			}
			assertNotNull(told.get("then"), told::toString);
			assertTrue(lines(told.get("then")).getFirst().endsWith(" for news."), told::toString);
			assertTrue(LoreBindTest.purse(engine, campaign) > purse);
			assertNull(act(engine, campaign, tell).get("then"));
		}
	}

	@Test
	void nothingASiteHoldsIsToldBeforeTheBandIsThereNorAFindsWorthBeforeABuyerSays() throws Exception {
		var found = find("a town with a site to delve", 12, w -> Arrays.stream(w.provinces)
				.filter(p -> !p.wild() && p.owner != World.NONE).flatMap(p -> Ground.places(w, p.id).stream())
				.filter(s -> s.kind() == PlaceKind.VAULT && !Worlds.things(w, s).isEmpty()).findFirst().orElse(null));
		Place site = found.it();
		Worlds.Thing thing = Worlds.things(found.world(), site).getFirst();
		String find = "e" + site.cause() + "-1", delve = "delve:p" + site.province() + ":e" + site.cause();
		try (Engine engine = engine(tempDb("lore-people-site"))) {
			String campaign = campaign(engine, found.seed(), found.world().provinces[site.province()].name);
			advanceMonths(engine, campaign, found.months());
			String ref = ref(engine, campaign, site.key());
			Map<String, Object> lead = leads(engine, campaign, 0).stream().filter(l -> delve.equals(l.get("id")))
					.findFirst().orElseThrow(), far = view(engine, campaign, Map.of("of", "place", "ref", ref));
			assertFalse(lead.containsKey("holds") || far.containsKey("holds") || far.containsKey("nature")
					|| Json.write(List.of(lead, far)).contains(thing.buyer() + " buys"));
			String reeve = (String) act(engine, campaign, Map.of("deed", "meet", "role", "reeve")).get("character");
			go(engine, campaign, ref);
			assertFalse(
					Json.write(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("here"))
							.contains("reeve of"),
					reeve);
			Map<String, Object> near = view(engine, campaign, Map.of("of", "place", "ref", ref));
			assertTrue(near.containsKey("holds") && near.containsKey("nature")
					&& "the party has not found this out".equals(((Map<?, ?>) near.get("unseen")).get("note")));
			act(engine, campaign, Map.of("deed", "take", "to", ref, "how", "searched"));
			go(engine, campaign, ref(engine, campaign, "p" + site.province() + "/town"));
			assertTrue(lines(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("open"))
					.stream().anyMatch(l -> l.contains(find + "); the " + thing.buyer() + " buys such things")));
			String other = thing.buyer().equals("innkeeper") ? "smith" : "innkeeper";
			Map<?, ?> ask = (Map<?, ?>) ((Map<?, ?>) view(engine, campaign,
					Map.of("of", "person", "role", other, "about", find)).get("about")).get("answer");
			assertEquals("ask", ask.get("answer"));
			assertTrue(((String) ask.get("who"))
					.endsWith(", " + thing.buyer() + " of " + found.world().provinces[site.province()].name));
			Object says = ((Map<?, ?>) view(engine, campaign,
					Map.of("of", "person", "role", thing.buyer(), "about", find)).get("about")).get("knows");
			Map<String, Object> sold = ok(tools(engine).world("ACT", campaign, op(),
					Map.of("deed", "give", "to", thing.buyer(), "what", find, "judged", "willing", "preview", true)));
			assertEquals(List.of("would give " + sold.get("paid") + " for it"), says, sold.toString());
		}
	}

	@Test
	void theFaultsOfThePlayTests() throws Exception {
		var found = find("an occupied town", 120, w -> Arrays.stream(w.provinces)
				.filter(p -> !p.wild() && p.occupied() && p.owner != World.NONE).findFirst().orElse(null));
		Province p = found.it();
		World w = found.world();
		try (Engine engine = engine(tempDb("lore-people-faults"))) {
			String setup = draft(engine, found.seed(), null, null);
			Realm any = w.landed().getFirst();
			for (Map<String, Object> asked : List.<Map<String, Object>> of(Map.of("of", "realm", "ref", any.name),
					Map.of("of", "map"), Map.of("of", "history", "ref", any.name))) {
				assertFalse(ok(tools(engine).world("VIEW", setup, null, asked)).isEmpty());
			}
			String campaign = campaign(engine, found.seed(), p.name);
			advanceMonths(engine, campaign, found.months());
			String owner = w.realm(p.owner).name, by = w.realm(p.controller).name;
			Map<String, Object> here = view(engine, campaign, Map.of("of", "here"));
			Map<String, Object> town = view(engine, campaign,
					Map.of("of", "place", "ref", ref(engine, campaign, "p" + p.id + "/town")));
			assertEquals(List.of(owner, by, owner, by), List.of(((String) here.get("owner")).split(" \\(")[0],
					((String) here.get("occupied_by")).split(" \\(")[0], town.get("held_by"), town.get("occupied_by")));
			assertTrue(lines(view(engine, campaign, Map.of("of", "person", "role", "reeve")).get("common"))
					.contains(p.name + " is held by " + owner));
			assertFalse(Json.write(List.of(here.get("prosperity"), here.get("devastation"), here.get("unrest")))
					.matches(".*\\d.*"));
			act(engine, campaign, Map.of("deed", "harm", "to", p.name, "amount", 1));
			// Only what is on the road stops a journey, never the band's own deeds (fault 6).
			assertTrue(Worlds.hooks(Worlds.world(engine.db(), Ref.id(campaign, Ref.CAMPAIGN)), p.id).stream()
					.noneMatch(l -> l.contains("Solo")));
		}
		var wild = find("two towns whose shortest road crosses the deep wild", 1, x -> {
			int[][] roads = Ground.days(x);
			return Arrays.stream(x.provinces).filter(a -> !a.wild())
					.flatMap(a -> Arrays.stream(x.provinces)
							.filter(b -> !b.wild() && Ground.path(x, roads, (c, d) -> Ground.leg(x, c, d), a.id, b.id)
									.stream().anyMatch(n -> x.provinces[n].wild()))
							.map(b -> new int[] {a.id, b.id}))
					.findFirst().orElse(null);
		});
		try (Engine engine = engine(tempDb("lore-people-road"))) {
			String campaign = campaign(engine, wild.seed(), wild.world().provinces[wild.it()[0]].name);
			advanceMonths(engine, campaign, wild.months());
			Map<String, Object> road = view(engine, campaign,
					Map.of("of", "road", "ref", wild.world().provinces[wild.it()[1]].name));
			List<?> legs = (List<?>) road.get("legs");
			assertEquals(road.containsKey("note"), Json.write(legs).contains("(deep wild)"));
			assertEquals(n(road.get("road")), legs.stream().mapToInt(l -> n(((Map<?, ?>) l).get("road"))).sum());
		}
	}

	@Test
	void aThroneThatIsBargainedForSaysHowAndTakesTheOffer() throws Exception {
		var found = find("an uneasy throne with its ruler at court", 60,
				w -> w.landed().stream()
						.filter(r -> r.capital != World.NONE && (lore.strategic.shared.Realms.wasUneasy(r) || r.regency)
								&& Worlds.where(w, r.ruler) == r.capital)
						.findFirst().orElse(null));
		try (Engine engine = engine(tempDb("lore-people-throne"))) {
			String campaign = campaign(engine, found.seed(), found.world().provinces[found.it().capital].name);
			advanceMonths(engine, campaign, found.months());
			String ruler = "person:" + found.it().ruler;
			Map<?, ?> want = ((List<?>) view(engine, campaign, Map.of("of", "person", "who", ruler)).get("wants"))
					.stream().map(x -> (Map<?, ?>) x).filter(x -> ((String) x.get("id")).endsWith(":bargain"))
					.findFirst().orElseThrow();
			assertTrue(((String) want.get("ends_by")).startsWith("promise service or leave to "), want.toString());
			Map<?, ?> asked = (Map<?, ?>) act(engine, campaign,
					Map.of("deed", "promise", "to", ruler, "terms", "service", "what", want.get("id"))).get("consent");
			assertEquals(List.of(want.get("cause") + " (weighs 3)"), asked.get("serves"));
		}
	}
}
