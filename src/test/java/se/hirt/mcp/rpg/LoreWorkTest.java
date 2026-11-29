package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import lore.bridge.Worlds;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.gen.WorldGen;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * Code design stage 4, section 7: work, places, roads, traces and the opening, through the engine.
 */
class LoreWorkTest {
	private static final int RANGE = 12, TROUBLE_DAYS = 8, MINUTES_PER_MONTH = DAYS_PER_MONTH * MINUTES_PER_DAY;
	private static final List<String> DENIED = List.of("nazgul", "mordor", "sauron", "gondor", "rohan", "moria",
			"skyrim", "azeroth", "warhammer", "westeros", "stormwind", "escann", "anbennar", "corinthia");

	/**
	 * A landed town and within 12 road days: a trouble whose owner, not the town's, pays; one whose
	 * owner is too poor; a ruin in a quiet province; and a town two provinces away with a trouble
	 * on the road.
	 */
	private record Work(World w, int[] days, Province town, Province paid, Province poor, Place ruin, Province far) {
	}

	private static final class Found {
		static final LoreBridgeTest.Found<Work> IT = find("a town with paid work in reach", 120, LoreWorkTest::work);
	}

	@Test
	void aTroubleIsPaidWorkAndResolvingItEndsItWithoutPayAndIsHeardLater() throws Exception {
		try (Engine engine = engine(tempDb("lore-settle"))) {
			Work k = Found.IT.it();
			World w = k.w();
			String campaign = campaign(engine, Found.IT.seed(), k.town().name);
			advanceMonths(engine, campaign, Found.IT.months());
			Trouble paid = Troubles.of(k.paid()).getFirst(), poor = Troubles.of(k.poor()).getFirst();
			Realm owner = w.realm(k.paid().owner);
			// The den and whom to speak to are LoreSecondTest's.
			// What it gives is LoreWantsTest's: a sound treasury pays it, a thin one half from the town.
			List<Map<String, Object>> leads = leads(engine, campaign, RANGE);
			String id = id(k.paid(), paid);
			Map<String, Object> paidLead = Map.of("id", id, "where", k.paid().name, "place",
					ref(engine, campaign, "p" + k.paid().id + "/town"), "from", owner.name, "cause",
					what(w, k.paid(), paid), "standing", 0, "pay",
					LoreWantsTest.gives(bounty(paid), Worlds.rules(w, k.paid().id, "reeve"), 0), "paid", "on report");
			// The twenty nearest are offered: each is listed, or twenty as near or nearer are.
			for (var lead : List.of(Map.entry(paidLead, k.days()[k.paid().id]),
					Map.entry(
							Map.<String, Object> of("id", id(k.poor(), poor), "where", k.poor().name, "place",
									ref(engine, campaign, "p" + k.poor().id + "/town"), "from",
									"the town of " + k.poor().name, "cause", what(w, k.poor(), poor), "pay",
									LoreWantsTest.gives(bounty(poor) / 2, Worlds.rules(w, k.poor().id, "reeve"), 0)),
							k.days()[k.poor().id]))) {
				assertTrue(
						leads.stream()
								.anyMatch(l -> l.entrySet().containsAll(lead.getKey().entrySet())
										&& lead.getValue().equals(l.get("days")))
								|| leads.size() == 20 && (Integer) leads.getLast().get("days") <= lead.getValue(),
						lead::toString);
			}

			// Ending it is done where it is: there, the trouble ends, its trace is the band's, and nothing is paid.
			go(engine, campaign, ref(engine, campaign, "p" + k.paid().id + "/town"));
			// There it is listed first, its cause told exactly (code design people, section 3).
			assertTrue(leads(engine, campaign, RANGE).stream()
					.anyMatch(l -> paidLead.entrySet().stream()
							.allMatch(e -> e.getKey().equals("cause") || e.getValue().equals(l.get(e.getKey())))
							&& Integer.valueOf(0).equals(l.get("days"))));
			int treasury = treasury(engine, campaign, owner.name);
			go(engine, campaign, LoreBindTest.outside(engine, campaign, w, k.paid()));
			Map<String, Object> settled = act(engine, campaign, Map.of("deed", "harm", "to", id, "how", "fought"));
			assertEquals(owner.name + ": 0", settled.get("standing"));
			assertEquals(treasury, treasury(engine, campaign, owner.name));
			List<String> events = lines(settled.get("events"));
			assertEquals(1, events.size(), events.toString());
			assertTrue(events.getFirst().contains(": A band led by Solo ") && events.getFirst().endsWith(" (fought)."));
			assertFalse(leads(engine, campaign, RANGE).stream()
					.anyMatch(l -> l.get("cause").equals(what(w, k.paid(), paid))));
			assertARebuildMatches(engine, campaign);
		}
	}

	@Test
	void aPlaceHoldsWhatTheTableSaysAndTheRoadItsLegs() throws Exception {
		try (Engine engine = engine(tempDb("lore-place"))) {
			Work k = Found.IT.it();
			World w = k.w();
			String campaign = campaign(engine, Found.IT.seed(), k.town().name);
			advanceMonths(engine, campaign, Found.IT.months());
			String ruin = ref(engine, campaign, k.ruin().key());
			go(engine, campaign, ruin);
			Map<String, Object> place = view(engine, campaign, Map.of("of", "place", "ref", ruin));
			assertEquals(List.of("no one", LoreNatureTest.coin(w, k.ruin()) + " gp"),
					List.of(place.get("in_it"), ((Map<?, ?>) place.get("holds")).get("coin")));
			act(engine, campaign, Map.of("deed", "take", "to", ruin, "how", "searched"));
			place = view(engine, campaign, Map.of("of", "place", "ref", ruin));
			assertEquals(Map.of("coin", "none", "things", List.of()), place.get("holds"));
			assertTrue(
					lines(place.get("lines")).getLast()
							.endsWith("A band led by Solo emptied the " + k.ruin().name() + " (searched)."),
					place.get("lines").toString());

			go(engine, campaign, ref(engine, campaign, "p" + k.town().id + "/town"));
			Map<String, Object> road = view(engine, campaign, Map.of("of", "road", "ref", k.far().name));
			List<?> legs = (List<?>) road.get("legs");
			assertEquals(List.of(2, k.days()[k.far().id]),
					List.of(legs.size(), legs.stream().mapToInt(l -> (Integer) ((Map<?, ?>) l).get("days")).sum()));
			assertTrue(legs.stream().anyMatch(l -> ((Map<?, ?>) l).containsKey("troubles")
					&& !((List<?>) ((Map<?, ?>) l).get("troubles")).isEmpty()), legs.toString());
		}
	}

	@Test
	void theCampaignOpensOnTheGeneratedWorldAndItsFirstMonthRunsAtTheMonthsEnd() throws Exception {
		try (Engine engine = engine(tempDb("lore-opening"))) {
			String campaign = campaign(engine, 1, null);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			String sql = "SELECT months || ' ' || log_hash AS w FROM lore_world WHERE campaign_id = ?";
			assertEquals("0 " + fresh(1, 0).log.hash(),
					engine.db().read(tx -> tx.queryOne(sql, cid)).orElseThrow().str("w"));
			assertEquals(Map.of("year", 200, "month", 12, "day", 1),
					engine.db().read(tx -> tx.get("campaign", cid)).map("calendar_json"));
			long clock = engine.db().read(tx -> GameTime.currentSeq(tx, cid));
			engine.sessions().advanceTime(op(), campaign, (int) (MINUTES_PER_MONTH - clock - 1), "to the month's end");
			assertTrue(engine.db().read(tx -> tx.queryOne(sql, cid)).orElseThrow().str("w").startsWith("0 "));
			assertEquals("Wednesday 30 December, year 200", view(engine, campaign, Map.of("of", "here")).get("date"));
			engine.sessions().advanceTime(op(), campaign, 1, "into the next");
			assertTrue(engine.db().read(tx -> tx.queryOne(sql, cid)).orElseThrow().str("w").startsWith("1 "));

			String other = (String) engine.campaigns().create(op(), null, null).get("campaign");
			List<?> towns = (List<?>) ((Map<?, ?>) ok(tools(engine).world("GENERATE", other, op(), Map.of("seed", 1)))
					.get("summary")).get("starting_towns");
			assertEquals(List.of(6L, 6L), List.of((long) towns.size(),
					towns.stream().map(t -> ((Map<?, ?>) t).get("realm")).distinct().count()));
		}
	}

	@Test
	void noNameOfTwoHundredWorldsIsAFamousWorks() {
		List<String> found = new ArrayList<>();
		for (long seed = 1; seed <= 200; seed++) {
			World w = WorldGen.generate(seed, World.NONE);
			List<String> names = new ArrayList<>(w.persons.stream().map(p -> p.name).toList());
			names.addAll(Arrays.stream(w.provinces).map(p -> p.name).toList());
			names.addAll(w.realms.stream().map(r -> r.name).toList());
			names.stream().filter(n -> DENIED.stream().anyMatch(d -> n.toLowerCase().contains(d))).forEach(found::add);
		}
		assertEquals(List.of(), found);
	}

	/**
	 * "a handful", "a band", "a host" for tier 1-2, 3, 4 and up (code design stage 4, section 4).
	 */
	static String strength(int tier) {
		return tier >= 4 ? "a host" : tier == 3 ? "a band" : "a handful";
	}

	/** Code design wants, section 2: 40 gp a point of a trouble's weight, its severity and one. */
	static int bounty(Trouble t) {
		return 40 * (t.severity() + 1);
	}

	private static String id(Province p, Trouble t) {
		return (t.kind() == TroubleKind.FEUD ? "order" : "safety") + ":p" + p.id + ":settle-"
				+ t.kind().name().toLowerCase();
	}

	private static String what(World w, Province p, Trouble t) {
		String began = ChronicleText.of(w, new Event.TroubleBegan(t.since(), p.id, t.kind(), t.severity()));
		return t.kind() == TroubleKind.FEUD ? began.substring(0, began.length() - 1) + ": to settle it, either way."
				: began;
	}

	private static Work work(World w) {
		// Leads and roads give this season's days.
		int[][] roads = Worlds.roads(w);
		for (Province t : w.provinces) {
			int[] days = roads[t.id];
			Realm owner = w.realm(t.owner);
			Predicate<Province> pays = p -> w.realm(p.owner).treasury >= 3
					* Math.max(w.realm(p.owner).income, bounty(Troubles.of(p).getFirst()));
			Province paid = troubled(w, days, p -> p.owner != t.owner && pays.test(p)),
					poor = troubled(w, days, p -> w.realm(p.owner).treasury < 3 * w.realm(p.owner).income);
			Place ruin = Arrays.stream(w.provinces).filter(p -> days[p.id] <= RANGE && quiet(w, p))
					.flatMap(p -> Ground.places(w, p.id).stream()).filter(p -> p.kind() == PlaceKind.RUIN).findFirst()
					.orElse(null);
			Province far = Arrays
					.stream(w.provinces).filter(
							p -> !p.wild()
									&& Ground.path(w, roads,
											(a, b) -> w.provinces[a].terrain.roadDays(w.provinces[b].terrain,
													w.season()),
											t.id, p.id).size() == 2
									&& Ground
											.path(w, roads,
													(a, b) -> w.provinces[a].terrain.roadDays(w.provinces[b].terrain,
															w.season()),
													t.id, p.id)
											.stream().anyMatch(q -> !Troubles.of(w.provinces[q]).isEmpty()))
					.findFirst().orElse(null);
			if (!t.wild() && owner != null && owner.kind.landed() && paid != null && poor != null && ruin != null
					&& far != null) {
				return new Work(w, days, t, paid, poor, ruin, far);
			}
		}
		return null;
	}

	/**
	 * The nearest province within 8 road days, as far as a trouble's news goes, whose first trouble
	 * began two months ago or more, so its news has arrived, and fits; or null.
	 */
	private static Province troubled(World w, int[] days, Predicate<Province> fits) {
		return Arrays.stream(w.provinces)
				.filter(p -> days[p.id] <= TROUBLE_DAYS && !Troubles.of(p).isEmpty()
						&& Troubles.of(p).getFirst().since() < w.month - 1 && w.realm(p.owner) != null && fits.test(p))
				.min(Comparator.comparingInt(p -> days[p.id])).orElse(null);
	}

	/**
	 * No trouble, lair or deep wild near it and unrest under 40: a site there has the table's last
	 * row.
	 */
	private static boolean quiet(World w, Province p) {
		return Troubles.of(p).isEmpty() && p.lair() == null && p.unrest < 40
				&& Arrays.stream(p.neighbors).noneMatch(n -> w.provinces[n].wild());
	}
}
