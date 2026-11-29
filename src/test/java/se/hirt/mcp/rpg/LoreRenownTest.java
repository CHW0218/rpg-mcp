package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lore.bridge.Worlds;
import lore.ground.Ground;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Terrain;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import lore.strategic.shared.CompanyRoster;
import lore.strategic.troubles.Trouble;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;

/** Code design stage 10 as amended in its section 6: rivals, relics, a name, and the seasons. */
class LoreRenownTest {
	@Test
	void workAnIdleCompanyEndsFirstNamesItAndIsOvertakenByIt() throws Exception {
		// Found by its end: a town's trouble ended by a company at month m, so it stood, contested, at m - 1.
		for (long seed = 1; seed <= SEEDS; seed++) {
			World w = fresh(seed, 36);
			Event.TroubleEnded end = w.log.events().stream()
					.filter(e -> e instanceof Event.TroubleEnded x && x.by() == Event.Ending.COMPANY
							&& x.month() >= HISTORY_MONTHS + 1 && !w.provinces[x.province()].wild())
					.map(e -> (Event.TroubleEnded) e).findFirst().orElse(null);
			if (end == null) {
				continue;
			}
			Province p = w.provinces[end.province()];
			String lead = LoreWantsTest.id(p, new Trouble(end.kind(), 0, 1)), company = w.realm(end.company()).name;
			try (Engine engine = engine(tempDb("lore-renown-overtaken"))) {
				String campaign = campaign(engine, seed, p.name);
				advanceMonths(engine, campaign, end.month() - HISTORY_MONTHS);
				Map<String, Object> want = leads(engine, campaign, 0).stream().filter(l -> lead.equals(l.get("id")))
						.findFirst().orElseThrow();
				assertTrue(
						lines(want.get("others")).stream().anyMatch(o -> o.matches(company + ", idle \\d days away")),
						want.toString());
				String quest = (String) act(engine, campaign, Map.of("deed", "take", "lead", lead)).get("quest");
				advanceMonths(engine, campaign, 1);
				assertEquals("Overtaken: " + month(engine, campaign, end.month()) + ": " + ChronicleText.of(w, end),
						engine.db().read(tx -> se.hirt.mcp.rpg.narrative.NarrativeService
								.questView(tx.get("quest", Ref.id(quest, "quest")))).get("summary"));
				assertTrue(ChronicleText.of(w, end).startsWith(company + " "));
				return;
			}
		}
		fail("No seed has a trouble a company ended in three years of play.");
	}

	/** A company standing at the lair it was hired to clear, in a town. */
	private static final class Hired {
		static final Found<Realm> IT = find("a company at the lair it was hired for", 120,
				w -> w.living(RealmKind.COMPANY).stream().filter(c -> {
					var a = CompanyRoster.army(w, c);
					if (a == null || c.company.state != CompanyState.RECLAIM || a.province != c.company.target) {
						return false;
					}
					Province t = w.provinces[a.province];
					return !t.wild() && t.lair() != null && w.log.events().stream().anyMatch(
							e -> e instanceof Event.Contract x && x.company() == c.id && x.province() == t.id);
				}).findFirst().orElse(null));
	}

	@Test
	void aCompanyHereIsMetWithItsCaptainWhoKnowsTheLairTheBandFoughtForHim() throws Exception {
		Realm c = Hired.IT.it();
		World w = Hired.IT.world();
		Province t = w.provinces[CompanyRoster.army(w, c).province];
		try (Engine engine = engine(tempDb("lore-renown-rival"))) {
			String campaign = campaign(engine, Hired.IT.seed(), t.name);
			advanceMonths(engine, campaign, Hired.IT.months());
			String captain = w.person(c.ruler).name;
			Map<?, ?> now = LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of()));
			assertTrue(lines(now.get("here")).contains(captain + ", captain of " + c.name), now.toString());
			Map<String, Object> who = Map.of("of", "person", "who", captain);
			assertEquals(List.of(), view(engine, campaign, who).get("between_us"));
			act(engine, campaign,
					Map.of("deed", "resolve", "lead", "safety:p" + t.id + ":clear-p" + t.id, "how", "fought"));
			List<String> between = lines(view(engine, campaign, who).get("between_us"));
			assertEquals(1, between.size(), between.toString());
			assertTrue(
					between.getFirst().endsWith(
							" cleared the lair in " + t.name + " (fought). " + c.name + " had been hired to clear it."),
					between.toString());
		}
	}

	/** A relic lying in its site whose claimant stands in a town, and another town. */
	private static final class Lying {
		static final Found<Worlds.Relic> IT = find("a relic someone in a town would have back", 1,
				w -> Worlds.relics(w).stream()
						.filter(r -> r.claimant() != World.NONE && Worlds.where(w, r.claimant()) != World.NONE
								&& !w.provinces[Worlds.where(w, r.claimant())].wild())
						.findFirst().orElse(null));
	}

	@Test
	void aRelicLiesWhereItsEventHappenedIsWantedAndBroughtHomeOnceAndGivesTheBandAName() throws Exception {
		World w = Lying.IT.world();
		Worlds.Relic relic = Lying.IT.it();
		for (Worlds.Relic r : Worlds.relics(w)) {
			Event made = w.log.events().get(r.site().cause());
			assertTrue(made.namedProvinces().contains(r.site().province()) || made instanceof Event.RealmFell x
					&& r.what().startsWith("the seal of " + w.realm(x.realm()).name));
		}
		Province home = w.provinces[Worlds.where(w, relic.claimant())];
		String name = relic.what().substring(0, relic.what().indexOf(" (")), to = w.person(relic.claimant()).name;
		Province far = Arrays.stream(w.provinces)
				.filter(p -> !p.wild() && p.id != home.id && p.id != relic.site().province()).findFirst().orElseThrow();
		try (Engine engine = engine(tempDb("lore-renown-relic"))) {
			String campaign = campaign(engine, Lying.IT.seed(), home.name);
			advanceMonths(engine, campaign, Lying.IT.months());
			Map<String, Object> site = Map.of("of", "place", "ref", ref(engine, campaign, relic.site().key()));
			go(engine, campaign, (String) site.get("ref"));
			Map<?, ?> holds = (Map<?, ?>) view(engine, campaign, site).get("holds");
			assertTrue(lines(holds.get("things")).contains(relic.what() + "; the elder buys such things"));
			assertARebuildMatches(engine, campaign);
			assertEquals(holds, view(engine, campaign, site).get("holds"));
			go(engine, campaign, ref(engine, campaign, "p" + home.id + "/town"));
			Map<String, Object> panel = Map.of("of", "person", "who", to);
			Map<?, ?> want = ((List<?>) view(engine, campaign, panel).get("wants")).stream().map(x -> (Map<?, ?>) x)
					.filter(x -> relic.what().equals(x.get("about"))).findFirst().orElseThrow();
			assertEquals(
					List.of("bring", 2,
							Character.toUpperCase(name.charAt(0)) + name.substring(1) + " lies in the "
									+ relic.site().name() + "."),
					List.of(want.get("ends_by"), want.get("weight"), want.get("cause")));
			assertEquals("strangers", view(engine, campaign, panel).get("calls_you"));

			act(engine, campaign, Map.of("deed", "resolve", "lead",
					"delve:p" + relic.site().province() + ":e" + relic.site().cause(), "how", "searched"));
			Map<String, Object> sale = act(engine, campaign, Map.of("deed", "sell", "find", relic.id(), "to", to));
			assertEquals(want.get("pay"), ((Map<?, ?>) sale.get("pay")).get("gp"));
			assertEquals(w.realm(w.provinces[home.id].owner).name + ": +10", sale.get("standing"));
			assertTrue(((String) sale.get("chronicle")).contains(" brought " + name + " home to " + to + ", "),
					sale.toString());
			String again = LoreAnswerTest.error(
					tools(engine).world("ACT", campaign, op(), Map.of("deed", "sell", "find", relic.id(), "to", to)));
			assertTrue(again.startsWith("No match for find \"" + relic.id() + "\""), again);
			String called = (String) view(engine, campaign, panel).get("calls_you");
			assertTrue(called.startsWith("the band that brought " + name + " home to " + to), called);
			assertEquals("strangers", view(engine, campaign, Map.of("of", "person", "role", "reeve", "place", far.name))
					.get("calls_you"));
		}
	}

	@Test
	void winterRoadsAreADayLongerTwoThroughMountainsAndWinterFoodDearer() throws Exception {
		try (Engine engine = engine(tempDb("lore-renown-seasons"))) {
			String campaign = campaign(engine, 1, null);
			for (int months : List.of(0, 3)) {
				advanceMonths(engine, campaign, months);
				World w = Worlds.world(engine.db(), Ref.id(campaign, Ref.CAMPAIGN));
				Province here = w.provinces[province(w, town(engine, campaign))];
				boolean winter = months == 0;
				Map<?, ?> now = LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of()));
				assertEquals(winter ? "winter: roads a day longer, food dearer, few wars begin"
						: "spring: roads clear again, and most wars begin now", now.get("season"));
				for (int n : here.neighbors) {
					Province to = w.provinces[n];
					int mountains = here.terrain == Terrain.MOUNTAINS || to.terrain == Terrain.MOUNTAINS ? 2 : 1;
					Map<String, Object> road = view(engine, campaign, Map.of("of", "road", "ref", to.name));
					assertEquals(Ground.leg(w, here.id, n) + (winter ? mountains : 0), road.get("days"), to.name);
				}
				String food = (String) ((Map<?, ?>) view(engine, campaign, Map.of("of", "market")).get("prices"))
						.get("food and lodging");
				double x = (1 + here.devastation / 100) * (winter ? 1.2 : 1) * (here.siege != null ? 1.5 : 1)
						* (List.of("GRAIN", "SALT", "WINE").contains(here.good.name()) ? 0.8 : 1)
						+ (here.prosperity < 4 ? 0.2 : 0);
				assertEquals(Math.clamp(Math.round(x * 100) / 100.0, 0.5, 3),
						Double.parseDouble(food.substring(food.indexOf("(x") + 2, food.length() - 1)));
			}
		}
	}
}
