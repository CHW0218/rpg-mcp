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
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.shared.Relations;
import lore.strategic.troubles.Troubles;
import lore.strategic.war.WarEffort;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;

/** Code design stage 6, section 5: the world answers and the turn has a shape. */
class LoreAnswerTest {
	private static final int MAX_NOW = 900, GP = 100;

	/**
	 * A town of a landed realm with bandits; a besieged town, a wasted one, a calm rich one and one
	 * with neither fort nor garrison.
	 */
	private record Towns(World w, Province town, Province siege, Province wasted, Province calm, Province bare) {
	}

	private static final class Found {
		static final LoreBridgeTest.Found<Towns> IT = find("towns of every kind", 60, LoreAnswerTest::towns);
	}

	@Test
	void everyResultOfACampaignWithAWorldCarriesTheState() throws Exception {
		try (Engine engine = engine(tempDb("lore-answer-now"))) {
			String campaign = at(engine);
			Map<?, ?> now = now(rpg(engine).restTime("ADVANCE", campaign, op(), Map.of("minutes", 10)));
			assertTrue(((String) now.get("at")).startsWith(Found.IT.it().town().name + ", "), now.toString());
			String bare = (String) engine.campaigns().create(op(), null, null).get("campaign");
			assertNull(now(rpg(engine).session("OPEN", bare, null, null)));
			for (long seed = 1; seed <= 10; seed++) {
				String other = LoreBridgeTest.campaign(engine, seed, null);
				int length = Json.write(now(rpg(engine).restTime("ADVANCE", other, op(), Map.of("minutes", 10))))
						.length();
				assertTrue(length <= MAX_NOW, "seed " + seed + ": " + length);
			}
		}
	}

	@Test
	void openWorkIsDealtWithThenReported() throws Exception {
		try (Engine engine = engine(tempDb("lore-answer-open"))) {
			String campaign = at(engine);
			Province town = Found.IT.it().town();
			String quest = (String) act(engine, campaign, Map.of("deed", "take", "lead", bandits(town))).get("quest");
			assertTrue(lines(now(world(engine).world("VIEW", campaign, null, Map.of())).get("open")).stream()
					.anyMatch(l -> l.contains(": to be dealt with") && l.endsWith("(" + quest + ")")));
			Map<?, ?> resolved = now(world(engine).world("ACT", campaign, op(),
					Map.of("deed", "resolve", "quest", quest, "how", "fought")));
			assertTrue(lines(resolved.get("open")).stream()
					.anyMatch(l -> l.contains(": report to ") && l.contains(" at " + town.name)), resolved.toString());
		}
	}

	@Test
	void aLocalOfficeHasOneHolderUntilTheTownChangesHands() throws Exception {
		var found = find("a town that changed hands", 60,
				w -> w.month > 2400 ? Arrays.stream(w.provinces)
						.filter(p -> !p.wild() && p.owner != World.NONE && p.ownerSince == w.month).findFirst()
						.orElse(null) : null);
		try (Engine engine = engine(tempDb("lore-answer-who"))) {
			String campaign = LoreBridgeTest.campaign(engine, found.seed(), null);
			advanceMonths(engine, campaign, found.months() - 1);
			Map<String, Object> ask = Map.of("of", "who", "role", "reeve", "place", found.it().name);
			Map<String, Object> before = view(engine, campaign, ask);
			assertEquals(before, view(engine, campaign, ask));
			advanceMonths(engine, campaign, 1);
			Map<String, Object> after = view(engine, campaign, ask);
			assertNotEquals(before.get("name"), after.get("name"));
			assertARebuildMatches(engine, campaign);
			assertEquals(after, view(engine, campaign, ask));
			String hash = engine.db().read(tx -> tx
					.queryOne("SELECT log_hash FROM lore_world WHERE campaign_id = ?", Ref.id(campaign, Ref.CAMPAIGN))
					.orElseThrow().str("log_hash"));
			assertEquals(fresh(found.seed(), found.months()).log.hash(), hash);
		}
		try (Engine engine = engine(tempDb("lore-answer-captain"))) {
			String campaign = at(engine);
			assertTrue(error(world(engine).world("VIEW", campaign, null,
					Map.of("of", "who", "role", "captain", "place", Found.IT.it().bare().name)))
					.contains("no captain"));
			assertTrue(error(world(engine).world("VIEW", campaign, null, Map.of("of", "who", "role", "baker")))
					.contains("reeve, innkeeper, captain, smith, priest, elder, healer"));
		}
	}

	@Test
	void meetingALocalMakesOneBoundCharacter() throws Exception {
		try (Engine engine = engine(tempDb("lore-answer-meet"))) {
			String campaign = at(engine);
			Map<String, Object> innkeeper = view(engine, campaign, Map.of("of", "who", "role", "innkeeper"));
			Map<String, Object> met = act(engine, campaign, Map.of("deed", "meet", "role", "innkeeper"));
			String character = (String) met.get("character");
			assertEquals(innkeeper.get("known_as"),
					engine.db().read(tx -> tx.get("character", Ref.id(character, Ref.CHARACTER))).str("name"));
			assertEquals(innkeeper.get("name"), ((Map<?, ?>) met.get("who")).get("name"));
			assertEquals(character,
					act(engine, campaign, Map.of("deed", "meet", "role", "innkeeper")).get("character"));
		}
	}

	@Test
	void pricesFollowTheProvinceAndWagesTheLeads() throws Exception {
		try (Engine engine = engine(tempDb("lore-answer-market"))) {
			Towns k = Found.IT.it();
			String campaign = at(engine);
			for (Province p : List.of(k.siege(), k.wasted(), k.calm())) {
				Map<?, ?> prices = (Map<?, ?>) view(engine, campaign, Map.of("of", "market", "place", p.name))
						.get("prices");
				for (String category : List.of("food and lodging", "arms and armour", "mounts", "tools and goods")) {
					String shown = (String) prices.get(category);
					assertEquals(multiplier(k.w(), p, category),
							Double.parseDouble(shown.substring(shown.indexOf("(x") + 2, shown.length() - 1)),
							p.name + " " + category);
				}
			}
			// A sellsword asks the arms wage of the wants (code design wants, section 2).
			Map<?, ?> wages = (Map<?, ?>) view(engine, campaign, Map.of("of", "market", "place", k.calm().name))
					.get("wages_per_day");
			assertEquals(List.of(Money.format(GP), Money.format(2 * GP)),
					List.of(wages.get("guard"), wages.get("sellsword")));
		}
	}

	@Test
	void aPanelWantsKnowsAndOffersFromItsOwnPlace() throws Exception {
		var found = find("a ruler at war whose realm is named far away this month", 60, LoreAnswerTest::war);
		try (Engine engine = engine(tempDb("lore-answer-panel"))) {
			String campaign = LoreBridgeTest.campaign(engine, found.seed(), null);
			advanceMonths(engine, campaign, found.months());
			World w = found.world();
			Realm r = w.realm(found.it()[0]);
			// By person:N: a namesake at the party's place wins over a name (code design stage 8).
			Map<String, Object> panel = view(engine, campaign, Map.of("of", "person", "who", "person:" + r.ruler));
			Map<?, ?> war = (Map<?, ?>) ((List<?>) panel.get("wants")).getFirst();
			assertEquals(
					List.of("arms", "service",
							r.name + " is outmatched in its war with " + w.realm(WarEffort.outmatchedBy(w, r)).name
									+ "."),
					List.of(war.get("kind"), war.get("ends_by"), war.get("cause")), panel.toString());
			// What is closed to the court is the ruler's (code design stage 8, section 4).
			assertTrue(
					lines(panel.get("private")).contains("the treasury of " + r.name + " holds "
							+ Worlds.world(engine.db(), Ref.id(campaign, Ref.CAMPAIGN)).realm(r.id).treasury + " gp"),
					panel.toString());
		}
		try (Engine engine = engine(tempDb("lore-answer-reeve"))) {
			String campaign = at(engine);
			Map<String, Object> reeve = view(engine, campaign, Map.of("of", "person", "who", "reeve"));
			assertTrue(((List<?>) reeve.get("wants")).stream()
					.anyMatch(x -> ((Map<?, ?>) x).get("id").equals(bandits(Found.IT.it().town()))), reeve.toString());
		}
	}

	@Test
	void everythingTheStateOffersIsAcceptedAsWritten() throws Exception {
		try (Engine engine = engine(tempDb("lore-answer-can"))) {
			String campaign = at(engine);
			List<String> can = lines(now(world(engine).world("VIEW", campaign, null, Map.of())).get("can"));
			assertTrue(can.getLast().startsWith("go: "), can.toString());
			for (String line : can) {
				String verb = line.substring(0, line.indexOf(": ")), rest = line.substring(verb.length() + 2);
				ToolResponse answer = switch (verb) {
				case "take" -> world(engine).world("ACT", campaign, op(),
						Map.of("deed", "take", "lead", rest.substring(rest.lastIndexOf('(') + 1, rest.length() - 1)));
				case "meet" -> world(engine).world("ACT", campaign, op(), Map.of("deed", "meet", "person", rest));
				case "go" -> {
					LivingWorldTools travel = new LivingWorldTools();
					travel.engine = engine;
					yield travel.worldTravel("MOVE_PARTY", campaign, op(),
							Map.of("to", rest.substring(rest.indexOf('(') + 1, rest.indexOf(')'))));
				}
				default -> fail("Unknown offer: " + line);
				};
				ok(answer);
			}
		}
	}

	private static String at(Engine engine) {
		String campaign = LoreBridgeTest.campaign(engine, Found.IT.seed(), Found.IT.it().town().name);
		advanceMonths(engine, campaign, Found.IT.months());
		return campaign;
	}

	private static Towns towns(World w) {
		// Bandits here and a rich enough town next door: the watch and an escort are hired here.
		Province town = first(w, p -> w.realm(p.owner) != null && w.realm(p.owner).kind.landed()
				&& Troubles.of(p).stream().anyMatch(t -> t.kind() == TroubleKind.BANDITS) && p.prosperity >= 5
				&& Arrays.stream(p.neighbors).anyMatch(n -> !w.provinces[n].wild() && w.provinces[n].prosperity >= 5));
		Province siege = first(w, p -> p.siege != null);
		Province wasted = first(w, p -> p.siege == null && p.devastation >= 30);
		Province calm = first(w, p -> p.siege == null && p.owner != World.NONE && !Relations.inWar(w, p.owner)
				&& p.prosperity >= 7 && p.devastation < 10);
		Province bare = first(w,
				p -> p.fort == 0 && Ground.bands(w, p.id).stream().noneMatch(b -> b.realm() == p.owner));
		return town == null || siege == null || wasted == null || calm == null || bare == null ? null
				: new Towns(w, town, siege, wasted, calm, bare);
	}

	private static Province first(World w, java.util.function.Predicate<Province> fits) {
		return Arrays.stream(w.provinces).filter(p -> !p.wild() && fits.test(p)).findFirst().orElse(null);
	}

	/**
	 * A landed realm outmatched in a war whose ruler sits at its capital; the last event naming it
	 * this month, named elsewhere; and an event of this month naming neither, still on the road
	 * (its day is past Day 1). As {realm, event, event}.
	 */
	private static int[] war(World w) {
		for (Realm r : w.living()) {
			if (!r.kind.landed() || WarEffort.outmatchedBy(w, r) == World.NONE
					|| w.armies.stream().anyMatch(a -> a.leader == r.ruler)) {
				continue;
			}
			int named = -1, far = -1;
			for (int e = w.log.size() - 1; e >= 0 && (named < 0 || far < 0); e--) {
				Event event = w.log.events().get(e);
				boolean mine = event.namedRealms().contains(r.id), elsewhere = !event.namedProvinces().isEmpty()
						&& !event.namedProvinces().contains(r.capital) && event.month() == w.month;
				if (!event.minor() && mine && named < 0) {
					named = elsewhere ? e : Integer.MAX_VALUE;
				} else if (!event.minor() && !mine && far < 0 && elsewhere && e % DAYS_PER_MONTH > 0) {
					far = e;
				}
				if (event.month() < w.month && far < 0) {
					break;
				}
			}
			if (named >= 0 && named != Integer.MAX_VALUE && far >= 0) {
				return new int[] {r.id, named, far};
			}
		}
		return null;
	}

	/** Code design stage 6, section 2; food and lodging by the season (stage 10, section 4). */
	private static double multiplier(World w, Province p, String category) {
		boolean food = category.equals("food and lodging"), arms = category.equals("arms and armour");
		boolean own = switch (p.good) {
		case GRAIN, SALT, WINE -> food;
		case IRON -> arms;
		case LIVESTOCK -> category.equals("mounts");
		default -> category.equals("tools and goods");
		};
		double x = (food ? (1 + p.devastation / 100) * new double[] {1.2, 1, 1, 0.9}[w.season().ordinal()] : 1)
				* (p.siege != null ? 1.5 : 1)
				* (arms && p.owner != World.NONE && Relations.inWar(w, p.owner) ? 1.25 : 1) * (own ? 0.8 : 1)
				+ (p.prosperity < 4 ? 0.2 : 0);
		return Math.clamp(Math.round(x * 100) / 100.0, 0.5, 3);
	}

	private static String bandits(Province p) {
		return "safety:p" + p.id + ":settle-bandits";
	}

	private static RpgTools rpg(Engine engine) {
		RpgTools tools = new RpgTools();
		tools.engine = engine;
		return tools;
	}

	private static WorldTools world(Engine engine) {
		return tools(engine);
	}

	static Map<?, ?> now(ToolResponse response) {
		ok(response);
		return (Map<?, ?>) ((Map<?, ?>) Json.readMap(((TextContent) response.firstContent()).text()).get("meta"))
				.get("now");
	}

	static String error(ToolResponse response) {
		assertTrue(response.isError());
		return (String) ((Map<?, ?>) Json.readMap(((TextContent) response.firstContent()).text()).get("error"))
				.get("message");
	}
}
