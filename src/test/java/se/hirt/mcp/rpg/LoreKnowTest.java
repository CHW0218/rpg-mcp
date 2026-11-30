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
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.persistence.Database;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.GameTime;

/** Code design stage 8, tests 2 to 9, through the tool as the game master calls it. */
class LoreKnowTest {
	private static final int MONTHS_PER_YEAR = 12, FAR = 10, NEAR = 3, SIEGE_DAYS = 20, TALK = 8, KNOWN = 40,
			YEARS_AGO = 36;
	private static final Map<String, Object> INNKEEPER = Map.of("of", "person", "role", "innkeeper");
	/**
	 * The last world {@link #change} saw and its holders, to find a change from one month to the
	 * next.
	 */
	private static final Object[] PREVIOUS = new Object[2];

	@Test
	void aChangeOfHolderReachesATownByRoadAndTheFarTruthIsWithheld() throws Exception {
		var found = find("a province changing hands far from a town", 60, LoreKnowTest::change);
		World w = found.world();
		int p = found.it()[0], town = found.it()[1], old = found.it()[2], road = Ground.days(w)[p][town];
		String name = w.provinces[p].name, age = " (news " + road + " days old)";
		String was = name + " is held by " + holder(w, old) + age,
				now = name + " is held by " + holder(w, w.provinces[p].owner) + age;
		Map<String, Object> province = Map.of("of", "province", "ref", name);
		try (Engine engine = engine(tempDb("lore-know-lag"))) {
			String campaign = campaign(engine, found.seed(), w.provinces[town].name);
			advanceMonths(engine, campaign, found.months() - 1);
			long arrival = ((long) found.months() * DAYS_PER_MONTH + found.it()[3] + road) * MINUTES_PER_DAY;
			advanceTo(engine, campaign, arrival - 1);
			assertTrue(lines(view(engine, campaign, province).get("known")).contains(was));
			assertTrue(about(engine, campaign, INNKEEPER, name).contains(was));
			assertTrue(lines(view(engine, campaign, Map.of("of", "map")).get("provinces")).contains(was));
			if (w.provinces[p].owner != World.NONE) {
				assertFalse(lines(view(engine, campaign, Map.of("of", "realm", "ref", holder(w, w.provinces[p].owner)))
						.get("known")).contains(now));
			}
			advanceTo(engine, campaign, arrival);
			String history = name + " was held by " + holder(w, old) + " until " + month(engine, campaign, w.month);
			assertTrue(lines(view(engine, campaign, province).get("known")).containsAll(List.of(now, history)));
			assertTrue(about(engine, campaign, INNKEEPER, name).containsAll(List.of(now, history)));
		}
	}

	@Test
	void whatIsClosedStaysWithItsCourtAndNothingKnownIsForgotten() throws Exception {
		var found = find("a claim pressed that reached a town of its realm", 1, LoreKnowTest::court);
		World w = found.world();
		int town = found.it()[0], other = found.it()[2];
		Realm r = w.realm(w.provinces[town].owner);
		try (Engine engine = engine(tempDb("lore-know-court"))) {
			String campaign = campaign(engine, found.seed(), w.provinces[town].name);
			String claim = "told: " + line(engine, campaign, w, w.log.events().get(found.it()[1]));
			advanceMonths(engine, campaign, found.months());
			List<String> innkeeper = about(engine, campaign, INNKEEPER, r.name);
			assertTrue(innkeeper.stream().anyMatch(l -> l.matches("the treasury of " + r.name + " is (thin|sound)")),
					innkeeper::toString);
			int claimed = w.log.events().get(found.it()[1]).month() / MONTHS_PER_YEAR + 1;
			assertTrue(about(engine, campaign, INNKEEPER, r.name, claimed).stream()
					.noneMatch(l -> l.contains(" holds ") || l.contains(claim.substring(6))));
			int treasury = Worlds.world(engine.db(), Ref.id(campaign, Ref.CAMPAIGN)).realm(r.id).treasury;
			assertTrue(lines(view(engine, campaign, Map.of("of", "person", "who", "person:" + r.ruler)).get("private"))
					.contains("the treasury of " + r.name + " holds " + treasury + " gp"));
			assertTrue(about(engine, campaign,
					Map.of("of", "person", "role", "innkeeper", "place", w.provinces[other].name), r.name).stream()
					.noneMatch(l -> l.contains("treasury")));
			assertTrue(about(engine, campaign, Map.of("of", "person", "role", "reeve"), r.name, claimed)
					.contains("told: " + line(engine, campaign, w, w.log.events().get(found.it()[1]))));

			// No forgetting (test 3): an open event of three years ago and more is not in talk, which shows the last
			// two years, and is reached by about from its year; about's cut is said (test 7).
			int old = w.log.size() - 1;
			while (w.log.events().get(old).month() > w.month - YEARS_AGO || w.log.events().get(old).minor()
					|| w.log.events().get(old).circle() == Event.Circle.CLOSED
					|| !w.log.events().get(old).namedRealms().contains(r.id)) {
				old--;
			}
			String said = line(engine, campaign, w, w.log.events().get(old));
			assertTrue(about(engine, campaign, INNKEEPER, r.name, w.log.events().get(old).month() / MONTHS_PER_YEAR + 1)
					.stream().anyMatch(l -> l.endsWith(": " + said)), said);
			assertTrue(
					innkeeper.getLast()
							.matches("and \\d+ older: ask about with since \\(a year\\) or a narrower subject"),
					innkeeper::toString);
			List<String> history = lines(view(engine, campaign, Map.of("of", "history", "ref", r.name)).get("lines"));
			List<String> talk = lines(view(engine, campaign, INNKEEPER).get("talk"));
			assertEquals(TALK, talk.size());
			assertTrue(history.size() >= KNOWN, history::toString);
			assertTrue(talk.stream().noneMatch(t -> t.endsWith(": " + said)), talk::toString);
		}
	}

	@Test
	void anUnseenSlayingIsFoundAndNoOneKnowsWhoDidIt() throws Exception {
		var found = find("a general with his army in a town away from his capital", 60, LoreKnowTest::general);
		World w = found.world();
		String general = w.person(found.it()[0]).name, town = w.provinces[found.it()[1]].name;
		Realm r = w.realm(found.it()[3]);
		try (Engine engine = engine(tempDb("lore-know-unseen"))) {
			String campaign = slain(engine, found, false);
			List<String> here = about(engine, campaign, INNKEEPER, town);
			assertTrue(
					here.stream()
							.anyMatch(l -> l.startsWith("saw: ") && l.endsWith(": " + general + " was found dead.")),
					here::toString);
			advanceTo(engine, campaign, clock(engine, campaign) + (found.it()[2] + 1) * (long) MINUTES_PER_DAY);
			List<String> capital = about(engine, campaign,
					Map.of("of", "person", "role", "reeve", "place", w.provinces[r.capital].name), town);
			assertTrue(capital.stream().anyMatch(l -> l.endsWith(": " + general + " was found dead.")),
					capital::toString);
			assertTrue(here.stream().noneMatch(l -> l.contains("Solo"))
					&& capital.stream().noneMatch(l -> l.contains("Solo")));
			assertEquals(0, Worlds.standing(engine.db(), Ref.id(campaign, Ref.CAMPAIGN), r.name));
		}
	}

	@Test
	void aNamedSlayingMovesRegardWhenItReachesTheCourtOrIsToldThere() throws Exception {
		var found = find("a general with his army in a town away from his capital", 60, LoreKnowTest::general);
		World w = found.world();
		Realm r = w.realm(found.it()[3]);
		Map<String, Object> realm = Map.of("of", "realm", "ref", r.name);
		int wronged = LoreWantsTest.wronged(Worlds.rules(w.person(r.ruler).temper)); // its ruler's, on the day
		try (Engine engine = engine(tempDb("lore-know-named"))) {
			String campaign = slain(engine, found, true);
			long clock = clock(engine, campaign);
			long arrival = clock - clock % MINUTES_PER_DAY + found.it()[2] * (long) MINUTES_PER_DAY;
			advanceTo(engine, campaign, arrival - MINUTES_PER_DAY);
			assertEquals(0, Worlds.standing(engine.db(), Ref.id(campaign, Ref.CAMPAIGN), (String) realm.get("ref")));
			advanceTo(engine, campaign, arrival + MINUTES_PER_DAY);
			assertEquals(wronged,
					Worlds.standing(engine.db(), Ref.id(campaign, Ref.CAMPAIGN), (String) realm.get("ref")));
			assertARebuildMatches(engine, campaign);
		}
		try (Engine engine = engine(tempDb("lore-know-tell"))) {
			String campaign = slain(engine, found, true);
			// A deed is dated by its own day: slain on the month's first.
			String deed = day(engine, campaign, w.month, 0) + ": A band led by Solo slew "
					+ w.person(found.it()[0]).name + ".";
			moveTo(engine, campaign, r.capital);
			act(engine, campaign, Map.of("deed", "tell", "to", "reeve", "what", deed));
			assertTrue(about(engine, campaign, Map.of("of", "person", "role", "reeve"), w.provinces[found.it()[1]].name)
					// A deed told is dated by its own day.
					.contains("told: " + deed));
			assertEquals(wronged,
					Worlds.standing(engine.db(), Ref.id(campaign, Ref.CAMPAIGN), (String) realm.get("ref")));
			assertARebuildMatches(engine, campaign);
		}
	}

	@Test
	void aNamesakeHereWinsAndNamesakesElsewhereAreNamedBack() throws Exception {
		var found = find("a local person who shares a name with a person of the world", 1, Worlds::namesake);
		World w = found.world();
		int town = Integer.parseInt(found.it()[0]), other = Integer.parseInt(found.it()[3]);
		Map<String, Object> asked = Map.of("of", "person", "who", found.it()[2]);
		try (Engine engine = engine(tempDb("lore-know-namesake"))) {
			String campaign = campaign(engine, found.seed(), w.provinces[town].name);
			advanceMonths(engine, campaign, found.months());
			Map<?, ?> who = (Map<?, ?>) view(engine, campaign, asked).get("who");
			assertEquals(found.it()[1], who.get("office"));
			moveTo(engine, campaign, Arrays.stream(w.provinces).filter(p -> !p.wild() && p.id != town && p.id != other)
					.findFirst().orElseThrow().id);
			String refused = LoreAnswerTest.error(tools(engine).world("VIEW", campaign, null, asked));
			assertTrue(refused.contains(who.get("known_as") + ", " + found.it()[1]) && refused.contains("person:N"),
					refused);
		}
	}

	/**
	 * A campaign at the general's town, his army there, and the general slain, seen and named or
	 * unseen.
	 */
	private static String slain(Engine engine, Found<int[]> found, boolean seen) {
		World w = found.world();
		String campaign = campaign(engine, found.seed(), w.provinces[found.it()[1]].name);
		advanceMonths(engine, campaign, found.months());
		act(engine, campaign,
				seen ? Map.of("deed", "harm", "to", w.person(found.it()[0]).name, "seen", true, "known_as", "company")
						: Map.of("deed", "harm", "to", w.person(found.it()[0]).name, "seen", false));
		return campaign;
	}

	/**
	 * A province that changed hands this month, the first event naming it this month and a town 10
	 * to 20 road days off that its news reaches within the month: province, town, old holder, day.
	 */
	private static int[] change(World w) {
		int[] owners = Arrays.stream(w.provinces).mapToInt(p -> p.owner).toArray();
		int[] before = PREVIOUS[0] == w ? (int[]) PREVIOUS[1] : null;
		PREVIOUS[0] = w;
		PREVIOUS[1] = owners;
		for (int p = 0; before != null && p < owners.length; p++) {
			int first = w.log.size() - 1, at = p;
			while (first > 0 && w.log.events().get(first - 1).month() == w.month) {
				first--;
			}
			int e = first;
			while (e < w.log.size() && !w.log.events().get(e).namedProvinces().contains(at)) {
				e++;
			}
			int[][] days = owners[p] != before[p] && e < w.log.size() ? Ground.days(w) : null;
			for (int t = 0; days != null && t < owners.length; t++) {
				if (!w.provinces[t].wild() && owners[t] != World.NONE && days[p][t] >= FAR && days[p][t] <= SIEGE_DAYS
						&& e % DAYS_PER_MONTH + days[p][t] < DAYS_PER_MONTH) {
					return new int[] {p, t, before[p], e % DAYS_PER_MONTH};
				}
			}
		}
		return null;
	}

	/**
	 * A town where more open news arrived in the last two years than talk shows, the last claim its
	 * realm pressed that reached it, and a town of another realm.
	 */
	private static int[] court(World w) {
		for (int e = w.log.size() - 1; e >= 0; e--) {
			if (w.log.events().get(e) instanceof Event.ClaimPressed c) {
				for (var t : w.provinces) {
					var other = Arrays.stream(w.provinces)
							.filter(o -> !o.wild() && o.owner != World.NONE && o.owner != t.owner).findFirst()
							.orElse(null);
					if (!t.wild() && t.owner == c.realm() && other != null && arrived(w, e, t.id)
							&& LoreSecondNowTest.recent(w, t.id) > TALK) {
						return new int[] {t.id, e, other.id};
					}
				}
			}
		}
		return null;
	}

	/**
	 * A general leading an army in a town 3 to 20 road days from his capital: general, town, days,
	 * realm.
	 */
	private static int[] general(World w) {
		int[][] days = Ground.days(w);
		for (Realm r : w.living()) {
			for (int g : r.kind.landed() && r.capital != World.NONE ? r.generals : List.<Integer> of()) {
				var army = w.armies.stream().filter(a -> a.leader == g).findFirst().orElse(null);
				if (army != null && !w.provinces[army.province].wild() && days[army.province][r.capital] >= NEAR
						&& days[army.province][r.capital] <= SIEGE_DAYS) {
					return new int[] {g, army.province, days[army.province][r.capital], r.id};
				}
			}
		}
		return null;
	}

	private static List<String> about(Engine engine, String campaign, Map<String, Object> who, String about) {
		return about(engine, campaign, who, about, null);
	}

	private static List<String> about(
		Engine engine, String campaign, Map<String, Object> who, String about, Integer since) {
		var params = new java.util.HashMap<>(who);
		params.put("about", about);
		if (since != null) {
			params.put("since", since);
		}
		return lines(((Map<?, ?>) view(engine, campaign, params).get("about")).get("knows"));
	}

	private static String holder(World w, int realm) {
		return realm == World.NONE ? "no one" : w.realm(realm).name;
	}

	private static long clock(Engine engine, String campaign) {
		return engine.db().read(tx -> GameTime.currentSeq(tx, Ref.id(campaign, Ref.CAMPAIGN)));
	}

	private static void advanceTo(Engine engine, String campaign, long minute) {
		engine.sessions().advanceTime(op(), campaign, (int) (minute - clock(engine, campaign)), "until then");
	}

	/** The party stands in the province's town at once, as if it had outrun the news. */
	private static void moveTo(Engine engine, String campaign, int province) {
		long cid = Ref.id(campaign, Ref.CAMPAIGN), at = place(engine, cid, "p" + province + "/town");
		engine.db().mutate(Database.Mutation.of("move_fixture", cid, op(), "GM", null), tx -> {
			tx.update("campaign", cid,
					Map.of("current_location_id", at, "revision", tx.get("campaign", cid).lng("revision") + 1));
			return Map.of();
		});
	}
}
