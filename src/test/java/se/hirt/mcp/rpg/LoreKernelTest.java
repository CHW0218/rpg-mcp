package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.bridge.Worlds;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import lore.strategic.troubles.Trouble;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * Code design kernel, A3, A5 and B3: every deed on every kind of thing is answered; what falls out.
 */
class LoreKernelTest {
	private static final List<String> DEEDS = List.of("give", "take", "harm", "promise", "tell");

	@Test
	void everyDeedOnEveryKindOfThingIsAnsweredInTheWorldsTerms() throws Exception {
		LoreBindTest.Bind k = LoreBindTest.Found.IT.it();
		World w = k.w();
		try (Engine engine = engine(tempDb("lore-kernel-total"))) {
			String campaign = LoreBindTest.at(engine);
			LoreBargainTest.rich(engine, campaign);
			Place site = site(w, k.town());
			String at = ref(engine, campaign, site.key()), town = ref(engine, campaign, "p" + k.town().id + "/town");
			go(engine, campaign, at);
			String line = lines(
					act(engine, campaign, Map.of("deed", "take", "to", at, "how", "searched")).get("events"))
					.getFirst();
			go(engine, campaign, town);
			var company = w.living(RealmKind.COMPANY).getFirst();
			Map<String, String> to = new LinkedHashMap<>();
			to.put("an officer", "reeve");
			to.put("a hand", Worlds.hands(w, k.town().id).get(1).name());
			to.put("a ruler", w.person(k.owner().ruler).name);
			to.put("a company's captain", w.person(company.ruler).name);
			to.put("a den", LoreBindTest.lead(k.town(), LoreBindTest.paid(w, k.town())));
			to.put("a company", company.name);
			to.put("a host or garrison", k.owner().name);
			to.put("a town", k.town().name);
			to.put("a site", at);
			to.put("a province", k.away().name);
			Map<String, String> what = new LinkedHashMap<>();
			what.put("coin", null);
			what.put("a find", "e" + site.cause() + "-1");
			what.put("a relic", Worlds.relics(w).getFirst().id());
			what.put("something the band knows", line);
			what.put("a matter closed to the band", "the armies of " + k.owner().name + " number ten thousand men");
			List<String> table = new ArrayList<>();
			for (String deed : DEEDS) {
				for (var t : to.entrySet()) {
					Map<String, Object> p = new LinkedHashMap<>(Map.of("deed", deed, "to", t.getValue(), "amount", 1,
							"how", "did as told", "judged", "hesitant", "days", 1));
					p.putAll(switch (deed) {
					case "give", "take" -> Map.of("coin", 1);
					case "promise" -> Map.of("what", to.get("a den"));
					case "tell" -> Map.of("what", line);
					default -> Map.of();
					});
					table.add(deed + " / " + t.getKey() + ": " + answer(engine, campaign, p));
				}
				for (var t : what.entrySet()) {
					Map<String, Object> p = new LinkedHashMap<>(
							Map.of("deed", deed, "to", "reeve", "how", "did as told", "judged", "hesitant", "terms",
									deed.equals("promise") && t.getValue() != null ? "silence" : "work", "coin", 1));
					if (t.getValue() != null) {
						p.put(deed.equals("harm") ? "to" : "what", t.getValue());
					}
					if (!deed.equals("promise")) {
						p.remove("terms");
					}
					table.add(deed + " / " + t.getKey() + ": " + answer(engine, campaign, p));
				}
			}
			assertEquals(DEEDS.size() * (to.size() + what.size()), table.size());
		}
	}

	/** An answer in the world's terms, never an error of the interface. */
	private static String answer(Engine engine, String campaign, Map<String, Object> params) {
		ToolResponse r = tools(engine).world("ACT", campaign, op(), params);
		assertFalse(r.isError(), () -> params + " " + r.content());
		Map<String, Object> m = ok(r);
		Object why = m.get("because") != null ? m.get("because") : m.get("consent");
		return m.get("did") + (why == null ? "" : " (" + why + ")");
	}

	/** Kernel A5: news that strangers did it pays nothing; the band's own telling does. */
	@Test
	void armedStrangersAreNotPaidUntilTheBandTellsItsOwn() throws Exception {
		LoreBindTest.Bind k = LoreBindTest.Found.IT.it();
		try (Engine engine = engine(tempDb("lore-kernel-strangers"))) {
			String campaign = LoreBindTest.at(engine);
			String id = LoreBindTest.lead(k.town(), LoreBindTest.paid(k.w(), k.town()));
			go(engine, campaign, LoreBindTest.outside(engine, campaign, k.w(), k.town()));
			String done = lines(
					act(engine, campaign, Map.of("deed", "harm", "to", id, "known_as", "strangers")).get("events"))
					.getFirst();
			go(engine, campaign, ref(engine, campaign, "p" + k.town().id + "/town"));
			assertNull(act(engine, campaign, Map.of("deed", "give", "to", "reeve", "coin", 1)).get("then"));
			assertTrue(lines(act(engine, campaign, Map.of("deed", "tell", "to", "reeve", "what", done)).get("then"))
					.getFirst().startsWith("The band was paid "));
		}
	}

	/**
	 * Kernel A3: the den's foes met and killed in the engine's fight end its trouble, with no call.
	 */
	@Test
	void aDenWhoseFoesDieInAFightIsEnded() throws Exception {
		LoreBindTest.Bind k = LoreBindTest.Found.IT.it();
		Trouble t = LoreBindTest.paid(k.w(), k.town());
		try (Engine engine = engine(tempDb("lore-kernel-fight"))) {
			String campaign = LoreBindTest.at(engine);
			String id = LoreBindTest.lead(k.town(), t);
			List<String> foes = lines(act(engine, campaign, Map.of("deed", "meet", "to", id)).get("foes"));
			assertEquals(Worlds.foes(k.w(), k.town().id, t).split(" ")[0], String.valueOf(foes.size()));
			engine.encounters().start(op(), campaign,
					map("party", List.of(LoreBindTest.pcRef(engine, campaign)), "foes", foes), null, null, null, null,
					null);
			for (String foe : foes) {
				engine.runtime().applyRuntimeChange(op(), campaign, foe,
						Map.of("kind", "DAMAGE", "amount", 1000, "reason", "a blade"));
			}
			assertFalse(leads(engine, campaign, 0).stream().anyMatch(l -> id.equals(l.get("id"))));
		}
	}

	/**
	 * Kernel A5: a thing taken seen and named fetches half from a buyer who knows; unseen, full.
	 */
	@Test
	void aStolenThingFetchesLessFromABuyerWhoKnowsItIsStolen() throws Exception {
		var found = find("a relic owned by the living, in a town's province", 1,
				w -> Worlds.relics(w).stream()
						.filter(r -> r.claimant() != World.NONE && !w.provinces[r.site().province()].wild()).findFirst()
						.orElse(null));
		List<String> paid = new ArrayList<>();
		for (boolean seen : List.of(true, false)) {
			try (Engine engine = engine(tempDb("lore-kernel-fence"))) {
				Worlds.Relic r = found.it();
				String campaign = campaign(engine, found.seed(), found.world().provinces[r.site().province()].name);
				advanceMonths(engine, campaign, found.months());
				String at = ref(engine, campaign, r.site().key());
				go(engine, campaign, at);
				act(engine, campaign, Map.of("deed", "take", "to", at, "by", seen ? "force" : "stealth"));
				go(engine, campaign, ref(engine, campaign, "p" + r.site().province() + "/town"));
				paid.add((String) act(engine, campaign,
						Map.of("deed", "give", "to", "elder", "what", r.id(), "judged", "willing")).get("paid"));
			}
		}
		int known = Integer.parseInt(paid.get(0).split(" ")[0]), unknown = Integer.parseInt(paid.get(1).split(" ")[0]);
		assertEquals(unknown / 2, known, paid.toString());
	}

	/**
	 * Kernel A5: those of the next town know the band's face by the road; a gift with a promise of
	 * silence keeps it from them.
	 */
	@Test
	void theNextTownKnowsTheBandUnlessItsWitnessWasPaidForSilence() throws Exception {
		LoreBindTest.Bind k = LoreBindTest.Found.IT.it();
		int[][] days = Ground.days(k.w());
		Province next = k.w().provinces[java.util.Arrays.stream(k.town().neighbors)
				.filter(n -> !k.w().provinces[n].wild()).findFirst().orElseThrow()];
		List<Object> called = new ArrayList<>();
		for (boolean hushed : List.of(false, true)) {
			try (Engine engine = new Engine(tempDb("lore-kernel-silence"),
					new se.hirt.mcp.rpg.dice.ScriptedRollService(42).queue(20, 20), "test")) {
				String campaign = LoreBindTest.at(engine);
				LoreBargainTest.rich(engine, campaign);
				String robbed = lines(
						act(engine, campaign, Map.of("deed", "take", "to", "reeve", "coin", 1, "by", "force"))
								.get("events"))
						.getFirst();
				if (hushed) {
					act(engine, campaign, Map.of("deed", "promise", "to", "reeve", "terms", "silence", "what", robbed,
							"coin", 50, "judged", "willing"));
				}
				engine.sessions().advanceTime(op(), campaign, (days[k.town().id][next.id] + 1) * 1440, "the road");
				called.add(view(engine, campaign, Map.of("of", "person", "role", "reeve", "place", next.name))
						.get("calls_you"));
			}
		}
		assertTrue(((String) called.get(0)).startsWith("the band that robbed "), called.toString());
		assertEquals("strangers", called.get(1));
	}

	/** Kernel A5: nothing in any view changes state. */
	@Test
	void aViewChangesNothing() throws Exception {
		try (Engine engine = engine(tempDb("lore-kernel-views"))) {
			String campaign = LoreBindTest.at(engine);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			String hash = Worlds.world(engine.db(), cid).log.hash();
			for (Map<String, Object> v : List.<Map<String, Object>> of(Map.of("of", "here"), Map.of("of", "leads"),
					Map.of("of", "person", "role", "reeve"), Map.of("of", "who", "role", "sellsword"))) {
				assertEquals(view(engine, campaign, v), view(engine, campaign, v));
			}
			assertEquals(hash, Worlds.world(engine.db(), cid).log.hash());
		}
	}

	/**
	 * The long-campaign fixes: a name is matched whole, then by the start of a word; never inside a
	 * word, and a fallen realm only whole. A captain is named as his company begins.
	 */
	@Test
	void aNameIsMatchedWholeThenByAWordsStartNeverInsideAWordNorAFallenRealmByAPart() throws Exception {
		var found = find("a captain named as his company begins, a living realm and a fallen one", 1, w -> {
			Realm company = w.living(RealmKind.COMPANY).stream().filter(c -> {
				String captain = w.person(c.ruler).name;
				return c.name.startsWith(captain) && Worlds.locals(w).values().stream().noneMatch(captain::equals)
						&& w.persons.stream().filter(x -> x.alive && x.name.equals(captain)).count() == 1
						&& Arrays.stream(w.provinces).noneMatch(p -> p.name.equals(captain));
			}).findFirst().orElse(null);
			Realm living = w.living().stream().filter(r -> word(w, r) != null).findFirst().orElse(null),
					fallen = w.realms.stream().filter(r -> !r.alive && word(w, r) != null).findFirst().orElse(null);
			return company == null || living == null || fallen == null ? null : new Realm[] {company, living, fallen};
		});
		Realm company = found.it()[0], living = found.it()[1], fallen = found.it()[2];
		String captain = found.world().person(company.ruler).name, word = word(found.world(), living);
		try (Engine engine = engine(tempDb("lore-kernel-names"))) {
			String campaign = campaign(engine, found.seed(), null);
			advanceMonths(engine, campaign, found.months());
			String met = (String) act(engine, campaign, Map.of("deed", "meet", "to", captain)).get("character");
			assertEquals(captain, engine.db().read(tx -> tx.get("character", Ref.id(met, Ref.CHARACTER))).str("name"));
			assertEquals(living.name,
					view(engine, campaign, Map.of("of", "realm", "ref", word.substring(0, 3))).get("realm"));
			assertEquals(fallen.name, view(engine, campaign, Map.of("of", "realm", "ref", fallen.name)).get("realm"));
			for (String part : List.of(word.substring(1, 4), word(found.world(), fallen).substring(0, 3))) {
				ToolResponse r = tools(engine).world("VIEW", campaign, null, Map.of("of", "realm", "ref", part));
				assertTrue(r.isError() && ((TextContent) r.firstContent()).text().contains("No match for realm"), part);
			}
		}
	}

	/**
	 * A capitalised word of four letters or more of the realm's name whose first three letters, and
	 * whose second to fourth, begin no word of another living realm's name.
	 */
	private static String word(World w, Realm r) {
		return Arrays
				.stream(r.name.split(" ")).filter(x -> x.length() >= 4 && Character.isUpperCase(x.charAt(0))
						&& !begun(w, r, x.substring(0, 3)) && !begun(w, null, x.substring(1, 4)))
				.findFirst().orElse(null);
	}

	/**
	 * Whether a word of a living realm's name, other than {@code r}'s, begins with {@code start}.
	 */
	private static boolean begun(World w, Realm r, String start) {
		return w.living().stream().filter(o -> o != r).flatMap(o -> Arrays.stream(o.name.toLowerCase().split(" ")))
				.anyMatch(x -> x.startsWith(start.toLowerCase()));
	}

	/** A site of the town's province that holds something. */
	private static Place site(World w, Province p) {
		return Ground.places(w, p.id).stream()
				.filter(s -> s.kind() != PlaceKind.TOWN && s.cause() != World.NONE && !Worlds.things(w, s).isEmpty())
				.findFirst().orElseThrow();
	}
}
