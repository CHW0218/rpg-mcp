package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * Code design stage 7, tests for part A: what the second play-test found, through WorldTools (tests
 * 2 and 3 are LoreSecondNowTest's).
 */
class LoreSecondTest {
	private static final int GP = 100;
	private static final List<PlaceKind> BANDIT_DENS = List.of(PlaceKind.RUIN, PlaceKind.FALLEN_COURT,
			PlaceKind.BATTLEFIELD);
	private static final String FOUND = "Nothing to report: what it holds is the party's.";

	/**
	 * A town of a landed realm, named by a part only it has, with grave bandits its realm pays for
	 * and a site they may den in; calm towns held for a term of office or more.
	 */
	private record Town(World w, Province town, Trouble bandits, List<Province> calm) {
	}

	private static final class Found {
		static final LoreBridgeTest.Found<Town> IT = find("a town with grave bandits", 60, LoreSecondTest::town);
	}

	@Test
	void aPersonIsFoundByNameOfficeAndIdAndARealmByAPartOfItsName() throws Exception {
		try (Engine engine = engine(tempDb("lore-second-person"))) {
			String campaign = at(engine);
			Town k = Found.IT.it();
			String reeve = (String) view(engine, campaign, Map.of("of", "who", "role", "reeve")).get("name");
			Realm owner = k.w().realm(k.town().owner);
			for (Map<String, Object> ask : List.<Map<String, Object>> of(Map.of("of", "person", "who", reeve),
					Map.of("of", "person", "role", "reeve"), Map.of("of", "person", "who", "reeve"))) {
				assertEquals(reeve, ((Map<?, ?>) view(engine, campaign, ask).get("who")).get("name"), ask.toString());
			}
			assertEquals(k.w().person(owner.ruler).name,
					((Map<?, ?>) view(engine, campaign, Map.of("of", "person", "who", "person:" + owner.ruler))
							.get("who")).get("name"));
			assertTrue(LoreAnswerTest
					.error(tools(engine).world("VIEW", campaign, null, Map.of("of", "person", "who", reeve + "x")))
					.contains("Nearest: " + reeve));
			assertTrue(LoreAnswerTest.error(tools(engine).world("VIEW", campaign, null, Map.of("of", "person")))
					.startsWith("No who given: it takes a name the views show, person:N, or role ("));
			assertTrue(LoreAnswerTest.error(tools(engine).world("ACT", campaign, op(), Map.of("deed", "meet")))
					.startsWith("No person given: it takes a name the views show, person:N, or role ("));
			assertEquals(owner.name, view(engine, campaign, Map.of("of", "realm", "ref", part(owner))).get("realm"));
		}
	}

	@Test
	void aDelvePaysWhatItHoldsAndCannotBeClaimed() throws Exception {
		try (Engine engine = engine(tempDb("lore-second-delve"))) {
			String campaign = at(engine);
			World w = Found.IT.it().w();
			Place site = sites(w, Found.IT.it().town(), Found.IT.it().bandits()).getFirst();
			Map<String, Object> taken = act(engine, campaign,
					Map.of("deed", "take", "lead", "delve:p" + site.province() + ":e" + site.cause()));
			assertEquals(FOUND, taken.get("report"));
			assertTrue(lines(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("open"))
					.contains(site.name() + ": go in and take what it holds (" + taken.get("quest") + ")"));
			long before = LoreBindTest.purse(engine, campaign);
			String worth = LoreWorkTest.worth(w, site, false), gp = worth.substring(worth.indexOf(", ") + 2);
			assertEquals(gp,
					act(engine, campaign, Map.of("deed", "resolve", "quest", taken.get("quest"), "how", "searched"))
							.get("found"));
			assertEquals(before + Long.parseLong(gp.split(" ")[0]) * GP, LoreBindTest.purse(engine, campaign));
			assertEquals(FOUND, refused(engine, campaign, Map.of("deed", "claim", "quest", taken.get("quest"))));
		}
	}

	@Test
	void aTroubleHasAPlaceASizeAndAPurseAndItsBountyFitsTheWages() throws Exception {
		try (Engine engine = engine(tempDb("lore-second-den"))) {
			String campaign = at(engine);
			Town k = Found.IT.it();
			int s = k.bandits().severity();
			Map<?, ?> lead = trouble(engine, campaign, k.town());
			Map<?, ?> den = (Map<?, ?>) lead.get("den");
			assertEquals(List.of("bandits", List.of(4, 8, 14).get(s - 1), "srd5e:creature/bandit", 15 * s * s + " gp"),
					List.of(den.get("what"), den.get("how_many"), den.get("stat_block"), den.get("holds")));
			assertTrue(((String) den.get("led_by")).endsWith(" (srd5e:creature/bandit-captain)"), den.toString());
			Map<String, Object> reeve = view(engine, campaign, Map.of("of", "who", "role", "reeve"));
			assertEquals(List.of(50 * s, reeve.get("name") + ", " + reeve.get("office")),
					List.of(lead.get("pay"), lead.get("speak_to")));

			Place site = sites(k.w(), k.town(), k.bandits()).stream()
					.filter(p -> ((String) den.get("where")).startsWith(p.name() + " (location:")).findFirst()
					.orElseThrow(() -> new AssertionError(den.toString()));
			String captain = ((String) den.get("led_by")).substring(0, ((String) den.get("led_by")).indexOf(" ("));
			assertEquals(den.get("how_many") + " bandits under " + captain + ", denning here",
					view(engine, campaign, Map.of("of", "place", "ref", ref(engine, campaign, site.key())))
							.get("dwellers"));
			assertEquals(lead, trouble(engine, campaign, k.town()));
			assertARebuildMatches(engine, campaign);
			assertEquals(lead, trouble(engine, campaign, k.town()));
			// The world's dice untouched: the next month runs as it would have.
			advanceMonths(engine, campaign, 1);
			assertEquals(fresh(Found.IT.seed(), Found.IT.months() + 1).log.hash(), engine.db().read(tx -> tx
					.queryOne("SELECT log_hash FROM lore_world WHERE campaign_id = ?", Ref.id(campaign, Ref.CAMPAIGN))
					.orElseThrow().str("log_hash")));
		}
	}

	@Test
	void handsForHireAreNamedAndMeetingOneMakesItsStatBlock() throws Exception {
		try (Engine engine = engine(tempDb("lore-second-hands"))) {
			String campaign = at(engine);
			List<?> hands = (List<?>) view(engine, campaign, Map.of("of", "who", "role", "sellsword")).get("hands");
			assertTrue(hands.size() >= 1 && hands.size() <= 3, hands.toString());
			assertEquals(hands, view(engine, campaign, Map.of("of", "who", "role", "sellsword")).get("hands"));
			Map<?, ?> hand = (Map<?, ?>) hands.getFirst();
			Map<?, ?> wages = (Map<?, ?>) view(engine, campaign, Map.of("of", "market")).get("wages_per_day");
			assertEquals(List.of(wages.get("sellsword") + " a day", true),
					List.of(hand.get("asks"), ((String) hand.get("was")).startsWith("a ")));
			String character = (String) act(engine, campaign, Map.of("deed", "meet", "person", hand.get("name")))
					.get("character");
			assertEquals("srd5e:creature/" + hand.get("is"), engine.db()
					.read(tx -> tx.get("character", Ref.id(character, Ref.CHARACTER))).str("origin_content_ref"));
		}
	}

	@Test
	void theOfficersOfATownDifferAndNoTwoShareAName() throws Exception {
		try (Engine engine = engine(tempDb("lore-second-officers"))) {
			String campaign = at(engine);
			Town k = Found.IT.it();
			// Ages are drawn: the first calm town whose three officers differ in name, age and years.
			Province calm = null;
			List<Map<String, Object>> panels = new ArrayList<>();
			for (int c = 0; calm == null && c < k.calm().size(); c++) {
				Province p = k.calm().get(c);
				panels = List.of("reeve", "innkeeper", "smith").stream()
						.map(role -> view(engine, campaign, Map.of("of", "person", "role", role, "place", p.name)))
						.toList();
				calm = distinct(panels, "who.name", "who.age", "voice.in_place") ? p : null;
			}
			assertNotNull(calm, panels::toString);
			// What they know is the town's (code design stage 8, section 0): no list by office.
			assertTrue(distinct(panels, "wants"), panels::toString);
			List<String> sites = Ground.places(k.w(), calm.id).stream().filter(p -> p.cause() != World.NONE)
					.map(Place::name).toList();
			for (Map<String, Object> panel : panels) {
				List<String> common = lines(panel.get("common"));
				assertEquals(sites, common.stream().filter(l -> l.contains(": "))
						.map(l -> l.substring(0, l.indexOf(": "))).toList());
			}
		}
		try (Engine engine = engine(tempDb("lore-second-names"))) {
			for (long seed = 1; seed <= 10; seed++) {
				String campaign = LoreBridgeTest.campaign(engine, seed, null);
				World w = fresh(seed, 0);
				for (Province p : w.provinces) {
					Set<String> names = new HashSet<>();
					for (String role : p.wild() ? List.<String> of()
							: List.of("reeve", "innkeeper", "smith", "priest", "elder", "healer")) {
						String name = (String) view(engine, campaign,
								Map.of("of", "who", "role", role, "place", p.name)).get("name");
						assertTrue(names.add(name), seed + " " + p.name + ": " + name);
					}
				}
			}
		}
	}

	@Test
	void regardIsNotSetByHandAndAStirTakesNoCoin() throws Exception {
		try (Engine engine = engine(tempDb("lore-second-refused"))) {
			String campaign = at(engine);
			Province town = Found.IT.it().town();
			assertEquals("Regard is not set by hand: it changes through deeds and work reported (stage 7, A1.9).",
					refused(engine, campaign, Map.of("deed", "standing", "realm", town.name)));
			assertEquals("stir takes no coin: what the party spent is its own (economy tools).",
					refused(engine, campaign, Map.of("deed", "stir", "province", town.name, "amount", 5, "coin", 10)));
		}
	}

	private static String at(Engine engine) {
		String campaign = LoreBridgeTest.campaign(engine, Found.IT.seed(), Found.IT.it().town().name);
		advanceMonths(engine, campaign, Found.IT.months());
		return campaign;
	}

	private static Town town(World w) {
		List<Province> calm = Arrays.stream(w.provinces).filter(p -> !p.wild() && p.owner != World.NONE
				&& Troubles.of(p).isEmpty() && p.unrest < 30 && p.devastation < 30 && w.month - p.ownerSince >= 240)
				.toList();
		for (Province p : w.provinces) {
			Realm owner = w.realm(p.owner);
			Trouble t = Troubles.of(p).stream().filter(x -> x.kind() == TroubleKind.BANDITS && x.severity() >= 2)
					.findFirst().orElse(null);
			if (!p.wild() && owner != null && owner.kind.landed() && t != null && !calm.isEmpty()
					&& owner.treasury >= 3 * 50 * t.severity() && !sites(w, p, t).isEmpty()
					&& w.realms.stream().filter(r -> r.name.contains(part(owner))).count() == 1) {
				return new Town(w, p, t, calm);
			}
		}
		return null;
	}

	/**
	 * The sites a bandit trouble may den in: a ruin, a fallen court or a battlefield older than it.
	 */
	private static List<Place> sites(World w, Province p, Trouble t) {
		return Ground.places(w, p.id).stream().filter(x -> BANDIT_DENS.contains(x.kind()) && x.since() <= t.since())
				.toList();
	}

	/** The last word of a realm's name. */
	private static String part(Realm r) {
		return r.name.substring(r.name.lastIndexOf(' ') + 1);
	}

	private static Map<?, ?> trouble(Engine engine, String campaign, Province p) {
		return leads(engine, campaign, 0).stream().filter(l -> l.get("id").equals("trouble:p" + p.id + ":BANDITS"))
				.findFirst().orElseThrow();
	}

	/** Whether the three panels differ in each key ("who.age" is age inside who). */
	private static boolean distinct(List<Map<String, Object>> panels, String ... keys) {
		return Arrays.stream(keys)
				.allMatch(key -> panels
						.stream().map(p -> key.contains(".")
								? ((Map<?, ?>) p.get(key.split("\\.")[0])).get(key.split("\\.")[1]) : p.get(key))
						.distinct().count() == 3);
	}

}
