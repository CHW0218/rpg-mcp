package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import lore.bridge.Worlds;
import java.util.Map;
import java.util.function.Predicate;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.companies.CompaniesTuning;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.report.ChronicleText;
import lore.strategic.war.WarEffort;
import lore.strategic.war.WarTuning;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.persistence.Database;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.GameTime;

/** Code design stage 3, section 5: news, leads and deeds, through the engine. */
class LoreDeedTest {
	private static final int MINUTES_PER_DAY = 1440, RANGE = 12, MAX_STIR = 20, MAX_ROB = 500;
	private static final int LAIR_PAYER_TREASURY = 90, LAIR_COIN_PER_TIER = 60;
	private static final List<PlaceKind> DELVE = List.of(PlaceKind.RUIN, PlaceKind.VAULT, PlaceKind.FALLEN_COURT,
			PlaceKind.BATTLEFIELD);

	/** A town and the work in reach of it, as party(World) finds them. */
	private record Work(World w, int[] days, Province town, Province lair, Province siege, Realm hire, Realm rich,
			Place delve) {
	}

	/** Found once, by the first test that needs it. */
	private static final class Party {
		static final Found<Work> FOUND = find("a town with work in reach", 120, LoreDeedTest::party);
	}

	@Test
	void newsArrivesByRoadAndLocalEventsAtOnce() throws Exception {
		Found<int[]> found = find("an event heard by road in its own month", 1, LoreDeedTest::heard);
		World w = found.world();
		int town = found.it()[0], event = found.it()[1], from = found.it()[2];
		try (Engine engine = engine(tempDb("lore-news"))) {
			String campaign = campaign(engine, found.seed(), w.provinces[town].name);
			String plague = line(engine, campaign, w, w.log.events().get(event));
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			long clock = engine.db().read(tx -> GameTime.currentSeq(tx, cid));
			long arrival = (found.months() * DAYS_PER_MONTH + event % DAYS_PER_MONTH + Ground.days(w)[from][town])
					* (long) MINUTES_PER_DAY;
			engine.sessions().advanceTime(op(), campaign, (int) (arrival - clock - 1), "almost");
			Map<String, Object> province = Map.of("of", "province", "ref", w.provinces[from].name);
			assertFalse(lines(view(engine, campaign, province).get("events")).contains(plague));
			assertFalse(news(engine, campaign).contains(plague));
			engine.sessions().advanceTime(op(), campaign, 1, "arrived");
			assertTrue(news(engine, campaign).contains(plague));
			assertTrue(lines(view(engine, campaign, province).get("events")).contains(plague));
		}
	}

	@Test
	void leadsNearThePartyAreOffered() throws Exception {
		try (Engine engine = engine(tempDb("lore-leads"))) {
			String campaign = party(engine);
			Work p = Party.FOUND.it();
			World w = p.w();
			int[] days = p.days();
			Province lair = p.lair(), siege = p.siege();
			Realm hire = p.hire();
			Place delve = p.delve();
			String made = ChronicleText.of(w, w.log.events().get(delve.cause()));
			List<Map<String, Object>> expected = List.of(
					Map.of("id", "lair:p" + lair.id, "kind", "lair", "where", lair.name, "place",
							ref(engine, campaign, "p" + lair.id + "/site" + lair.lair().causeEvent()), "days",
							days[lair.id], "who", w.realm(lair.owner).name, "what",
							"A lair troubles " + lair.name + ": " + LoreWorkTest.strength(lair.lair().tier())
									+ " of beasts.",
							"pay", LAIR_COIN_PER_TIER * lair.lair().tier(), "terms",
							"bounty in gp, 60 for each time it is beaten back", "standing", 0),
					Map.of("id", "hire:p" + hire.capital, "kind", "hire", "where", w.provinces[hire.capital].name,
							"place", ref(engine, campaign, "p" + hire.capital + "/town"), "days", days[hire.capital],
							"who", hire.name, "what",
							hire.name + " is hiring against " + w.realm(WarEffort.outmatchedBy(w, hire)).name + ".",
							"pay", WarTuning.HIRE_COST, "terms", "bounty in gp", "standing", 0),
					Map.of("id", "siege:p" + siege.id, "kind", "siege", "where", siege.name, "place",
							ref(engine, campaign, "p" + siege.id + "/town"), "days", days[siege.id], "who",
							w.realm(siege.owner).name, "what",
							siege.name + " is under siege by " + w.realm(siege.siege.besieger).name + ", month "
									+ siege.siege.months + "."),
					Map.of("id", "delve:p" + delve.province() + ":e" + delve.cause(), "kind", "delve", "where",
							w.provinces[delve.province()].name, "place", ref(engine, campaign, delve.key()), "days",
							days[delve.province()], "what",
							delve.name() + ": " + made.substring(0, made.length() - 1) + " in the year "
									+ (delve.since() / WorldTuning.MONTHS_PER_YEAR + 1) + ".",
							"holds",
							view(engine, campaign, Map.of("of", "place", "ref", ref(engine, campaign, delve.key())))
									.get("holds")));
			for (Map<String, Object> lead : expected) {
				// Whom to speak to is LoreSecondTest's.
				assertTrue(leads(engine, campaign, (int) lead.get("days")).stream().peek(l -> l.remove("speak_to"))
						.toList().contains(lead), lead::toString);
			}
			List<Integer> nearestFirst = leads(engine, campaign, RANGE).stream().map(l -> (Integer) l.get("days"))
					.toList();
			assertEquals(nearestFirst.stream().sorted().toList(), nearestFirst);
			assertFalse(
					leads(engine, campaign, days[siege.id] - 1).stream().anyMatch(l -> l.get("kind").equals("siege")));
		}
	}

	@Test
	void eachDeedChangesWhatItSaysAndEachBoundRefuses() throws Exception {
		try (Engine engine = engine(tempDb("lore-deeds"))) {
			String campaign = party(engine);
			Work p = Party.FOUND.it();
			World w = p.w();
			Province town = p.town(), lair = p.lair(), siege = p.siege();
			String rich = p.rich().name;
			Map<String, Object> cleared = act(engine, campaign,
					Map.of("deed", "resolve", "lead", "lair:p" + lair.id, "how", "fought"));
			// The lair is far: its state is the deed's own result, not a view's.
			String now = (String) cleared.get("now");
			assertTrue(now
					.startsWith("a lair: " + LoreWorkTest.strength(lair.lair().tier() - 1) + " of beasts, devastation ")
					&& now.endsWith(" (" + Math.round(lair.devastation - CompaniesTuning.LAIR_CLEAR_DEVASTATION) + ")"),
					now);
			assertEquals(w.realm(lair.owner).name + ": 0", cleared.get("standing"));
			assertEquals("That work is resolved: lair:p" + lair.id,
					refused(engine, campaign, Map.of("deed", "resolve", "lead", "lair:p" + lair.id, "how", "again")));

			int treasury = treasury(engine, campaign, rich);
			// The treasury's number is closed to the party: what moved, and the treasury in words.
			String paid = "paid 500 gp; the treasury of " + rich + " is ",
					took = "took 100 gp; the treasury of " + rich + " is ";
			assertTrue(
					String.valueOf(act(engine, campaign, Map.of("deed", "pay", "realm", rich, "coin", 500)).get("now"))
							.matches(paid + "(thin|sound)"));
			assertEquals(treasury + 500, treasury(engine, campaign, rich));
			assertTrue(String.valueOf(act(engine, campaign,
					Map.of("seen", true, "known_as", "company", "deed", "rob", "realm", rich, "coin", 100)).get("now"))
					.matches(took + "(thin|sound)"));
			assertEquals(treasury + 400, treasury(engine, campaign, rich));
			assertEquals("coin must be 1 to 2000.",
					refused(engine, campaign, Map.of("deed", "pay", "realm", rich, "coin", 2001)));
			assertEquals("coin must be 1 to 500.",
					refused(engine, campaign, Map.of("deed", "rob", "realm", rich, "coin", 501)));

			Object stirred = act(engine, campaign, Map.of("seen", true, "known_as", "company", "deed", "stir",
					"province", town.name, "amount", MAX_STIR)).get("now");
			assertEquals("unrest " + shown(engine, campaign, town, "unrest", town.unrest + MAX_STIR), stirred);
			assertEquals("The province must be the party's or a neighbour of it.",
					refused(engine, campaign, Map.of("deed", "stir", "province", lair.name, "amount", 5)));
			assertEquals("amount must be -20 to 20.",
					refused(engine, campaign, Map.of("deed", "stir", "province", town.name, "amount", 21)));

			assertEquals(
					"besieged by " + w.realm(siege.siege.besieger).name + ", month "
							+ Math.max(0, siege.siege.months - 3),
					act(engine, campaign, Map.of("seen", true, "known_as", "company", "deed", "siege", "province",
							siege.name, "months", -3)).get("now"));
			assertEquals(town.name + " is not under siege.",
					refused(engine, campaign, Map.of("deed", "siege", "province", town.name, "months", 1)));
			assertEquals("months must be -3 to 3.",
					refused(engine, campaign, Map.of("deed", "siege", "province", siege.name, "months", 4)));

			String ruins = ref(engine, campaign, p.delve().key());
			act(engine, campaign, Map.of("deed", "resolve", "lead",
					"delve:p" + p.delve().province() + ":e" + p.delve().cause(), "how", "searched"));
			assertFalse(leads(engine, campaign, p.days()[p.delve().province()]).stream()
					.anyMatch(l -> ruins.equals(l.get("place"))));

			var far = w.living().stream().filter(r -> r.kind.landed() && r.capital != town.id)
					.map(r -> w.person(r.ruler)).filter(x -> x != null && x.exiledFrom == World.NONE
							&& w.armies.stream().noneMatch(a -> a.leader == x.id))
					.findFirst().orElseThrow();
			assertEquals(far.name + " must be in the party's province.",
					refused(engine, campaign, Map.of("deed", "slay", "person", "person:" + far.id)));
		}
	}

	@Test
	void slayingARulerInThePartysProvinceBringsASuccession() throws Exception {
		try (Engine engine = engine(tempDb("lore-slay"))) {
			String campaign = campaign(engine, 1, null);
			Realm realm = capitalRealm(engine, campaign);
			String ruler = fresh(1, 0).person(realm.ruler).name;
			List<String> events = lines(
					act(engine, campaign, Map.of("seen", true, "known_as", "company", "deed", "slay", "person", ruler))
							.get("events"));
			assertTrue(
					events.get(1).startsWith(
							month(engine, campaign, 2399) + ": " + ruler + " of " + realm.name + " died aged "),
					events.toString());
			assertTrue(lines(view(engine, campaign, Map.of("of", "history", "ref", realm.name)).get("lines"))
					.containsAll(events));
			assertFalse(lines(view(engine, campaign, Map.of("of", "realm", "ref", realm.name)).get("known"))
					.contains(realm.name + " is ruled by " + ruler));
		}
	}

	@Test
	void aRebuildFromTheRowsReplaysTheDeeds() throws Exception {
		try (Engine engine = engine(tempDb("lore-replay"))) {
			String campaign = campaign(engine, 1, null);
			Realm realm = capitalRealm(engine, campaign);
			act(engine, campaign, Map.of("seen", true, "known_as", "company", "deed", "slay", "person",
					fresh(1, 0).person(realm.ruler).name));
			engine.sessions().advanceTime(op(), campaign, 120 * MINUTES_PER_DAY, "four months");
			act(engine, campaign, Map.of("deed", "pay", "realm", realm.name, "coin", 2000));
			engine.sessions().advanceTime(op(), campaign, 120 * MINUTES_PER_DAY, "four months");
			act(engine, campaign, Map.of("seen", true, "known_as", "company", "deed", "stir", "province",
					town(engine, campaign), "amount", 20));
			engine.sessions().advanceTime(op(), campaign, 120 * MINUTES_PER_DAY, "four months");
			advanceYears(engine, campaign, 1);
			assertARebuildMatches(engine, campaign);
		}
	}

	/** A rebuild from the rows gives the cached world's log hash, ledger and map. */
	static void assertARebuildMatches(Engine engine, String campaign) {
		Map<String, Object> cached = view(engine, campaign, Map.of("of", "map"));
		long cid = Ref.id(campaign, Ref.CAMPAIGN);
		String ledger = Worlds.ledger(engine.db(), cid);
		// A new revision on the row makes the next read rebuild the world from the rows.
		engine.db().mutate(Database.Mutation.of("rebuild_fixture", cid, op(), "GM", null), tx -> {
			Row row = tx.queryOne("SELECT * FROM lore_world WHERE campaign_id = ?", cid).orElseThrow();
			tx.update("lore_world", row.id(), Map.of("revision", row.lng("revision") + 1));
			return Map.of();
		});
		assertEquals(List.of(), warnings(engine, campaign), "the replay's log hash differs");
		assertEquals(cached, view(engine, campaign, Map.of("of", "map")));
		assertEquals(ledger, Worlds.ledger(engine.db(), cid), "the rebuilt ledger differs");
	}

	@Test
	void restoringACheckpointRemovesTheDeed() throws Exception {
		try (Engine engine = engine(tempDb("lore-deed-rewind"))) {
			String campaign = party(engine);
			String rich = Party.FOUND.it().rich().name;
			int treasury = treasury(engine, campaign, rich);
			String checkpoint = (String) engine.checkpoints().create(op(), campaign, "before").get("checkpoint");
			act(engine, campaign, Map.of("deed", "pay", "realm", rich, "coin", 300));
			engine.checkpoints().restore(op(), campaign, checkpoint, "back");
			assertEquals(0L, (long) engine.db().read(tx -> tx.count("SELECT COUNT(*) FROM lore_deed")));
			assertEquals(treasury, treasury(engine, campaign, rich));
		}
	}

	@Test
	void standingIsTheSumOfTheDeedsAndUnclaimedWorkAddsNone() throws Exception {
		// Code design stage 3, section 3: a payment adds a point of standing for each 100 gp.
		try (Engine engine = engine(tempDb("lore-standing"))) {
			String campaign = party(engine);
			Work p = Party.FOUND.it();
			Province lair = p.lair();
			String rich = p.rich().name;
			act(engine, campaign, Map.of("deed", "pay", "realm", rich, "coin", 1000));
			act(engine, campaign, Map.of("deed", "pay", "realm", rich, "coin", 399));
			String owner = p.w().realm(lair.owner).name;
			int before = (int) view(engine, campaign, Map.of("of", "realm", "ref", owner)).get("standing");
			act(engine, campaign, Map.of("deed", "resolve", "lead", "lair:p" + lair.id, "how", "fought"));
			assertEquals(13, view(engine, campaign, Map.of("of", "realm", "ref", rich)).get("standing"));
			assertEquals(before, view(engine, campaign, Map.of("of", "realm", "ref", owner)).get("standing"));
		}
	}

	/** The realm whose capital the campaign opened in, as the world had it in the first month. */
	private static Realm capitalRealm(Engine engine, String campaign) {
		World w = fresh(1, 0);
		Realm realm = w.realm(w.provinces[province(w, town(engine, campaign))].owner);
		assertEquals(town(engine, campaign), w.provinces[realm.capital].name);
		return realm;
	}

	/** A campaign in the party's town, in the month it was found in. */
	private static String party(Engine engine) {
		String campaign = campaign(engine, Party.FOUND.seed(), Party.FOUND.it().town().name);
		advanceMonths(engine, campaign, Party.FOUND.months());
		return campaign;
	}

	/**
	 * A landed town, not besieged and with room to stir, and within 12 road days of it: a lair of
	 * tier 2 or more beyond its neighbours whose owner pays and that clearing leaves devastated or
	 * at 0, the nearest siege at an owned town, a realm hiring, a delve, and a realm other than the
	 * lair's owner with coin to rob after a payment.
	 */
	private static Work party(World w) {
		int[][] roads = Ground.days(w);
		for (Province t : w.provinces) {
			int[] days = roads[t.id];
			Realm owner = w.realm(t.owner);
			Province lair = nearest(w, days, p -> p.lair() != null && p.lair().tier() > 1 && p.id != t.id
					&& arrived(w, p.lair().causeEvent(), t.id) && Arrays.stream(t.neighbors).noneMatch(n -> n == p.id)
					&& w.realm(p.owner) != null && w.realm(p.owner).treasury >= LAIR_PAYER_TREASURY
					&& p.devastation >= CompaniesTuning.LAIR_CLEAR_DEVASTATION);
			// A siege of three months is old enough to have reached a town 12 road days off.
			Province siege = nearest(w, days, p -> p.siege != null && p.siege.months >= 3);
			Realm hire = w.living().stream()
					.filter(r -> r.kind.landed() && r.capital != World.NONE && days[r.capital] <= RANGE
							&& r.treasury >= WarTuning.HIRE_COST && WarEffort.outmatchedBy(w, r) != World.NONE)
					.findFirst().orElse(null);
			Realm rich = w.living().stream().filter(r -> lair != null && r.id != lair.owner)
					.max(Comparator.comparingInt(r -> r.treasury)).orElse(null);
			Place delve = Arrays.stream(w.provinces).filter(p -> days[p.id] <= RANGE)
					.flatMap(p -> Ground.places(w, p.id).stream())
					.filter(p -> DELVE.contains(p.kind()) && arrived(w, p.cause(), t.id))
					.min(Comparator.comparingInt(p -> days[p.province()])).orElse(null);
			if (!t.wild() && owner != null && owner.kind.landed() && t.siege == null
					&& t.unrest + MAX_STIR <= WorldTuning.UNREST_MAX && rich != null && rich.treasury + 400 >= MAX_ROB
					&& siege != null && !siege.wild() && siege.owner != World.NONE && hire != null && delve != null) {
				return new Work(w, days, t, lair, siege, hire, rich, delve);
			}
		}
		return null;
	}

	/** The province nearest by {@code days} within 12 that fits, the first on a tie, or null. */
	private static Province nearest(World w, int[] days, Predicate<Province> fits) {
		return Arrays.stream(w.provinces).filter(p -> days[p.id] <= RANGE && fits.test(p))
				.min(Comparator.comparingInt(p -> days[p.id])).orElse(null);
	}

	/**
	 * A town and a major event of the month that names neither it nor its owner and reaches it
	 * within the month from the nearest province it names: the town, the event and that province.
	 */
	private static int[] heard(World w) {
		int[][] days = Ground.days(w);
		for (int e = w.log.size() - 1; w.log.events().get(e).month() == w.month; e--) {
			var event = w.log.events().get(e);
			for (Province t : w.provinces) {
				int from = event.namedProvinces().stream().min(Comparator.comparingInt(p -> days[p][t.id]))
						.orElse(t.id);
				if (from != t.id && !t.wild() && !event.minor() && !event.namedRealms().contains(t.owner)
						&& e % DAYS_PER_MONTH + days[from][t.id] < DAYS_PER_MONTH) {
					return new int[] {t.id, e, from};
				}
			}
		}
		return null;
	}

	/** The province's {@code key} as the view shows it, checked to be {@code value} rounded. */
	private static String shown(Engine engine, String campaign, Province p, String key, double value) {
		String shown = (String) view(engine, campaign, Map.of("of", "province", "ref", p.name)).get(key);
		assertEquals(shown.substring(0, shown.indexOf(" (")) + " (" + Math.round(value) + ")", shown);
		return shown;
	}

	@SuppressWarnings("unchecked")
	static List<Map<String, Object>> leads(Engine engine, String campaign, int days) {
		return (List<Map<String, Object>>) view(engine, campaign, Map.of("of", "leads", "days", days)).get("leads");
	}

	/** A realm's treasury is closed to the party: read from the world the bridge holds. */
	static int treasury(Engine engine, String campaign, String realm) {
		return Worlds.world(engine.db(), Ref.id(campaign, Ref.CAMPAIGN)).realms.stream()
				.filter(r -> r.name.equals(realm)).findFirst().orElseThrow().treasury;
	}

	static String ref(Engine engine, String campaign, String key) {
		return Ref.of(Ref.LOCATION, place(engine, Ref.id(campaign, Ref.CAMPAIGN), key));
	}

	static List<String> news(Engine engine, String campaign) {
		return ((List<?>) view(engine, campaign, Map.of("of", "here")).get("news")).stream()
				.map(n -> (String) ((Map<?, ?>) n).get("text")).toList();
	}

	static List<String> lines(Object list) {
		return ((List<?>) list).stream().map(Object::toString).toList();
	}

	static Map<String, Object> view(Engine engine, String campaign, Map<String, Object> params) {
		return ok(tools(engine).world("VIEW", campaign, null, params));
	}

	static Map<String, Object> act(Engine engine, String campaign, Map<String, Object> params) {
		return ok(tools(engine).world("ACT", campaign, op(), params));
	}

	/** The message of the validation error that refuses the deed. */
	static String refused(Engine engine, String campaign, Map<String, Object> params) {
		ToolResponse response = tools(engine).world("ACT", campaign, op(), params);
		Map<?, ?> error = (Map<?, ?>) Json.readMap(((TextContent) response.firstContent()).text()).get("error");
		assertEquals("VALIDATION_FAILED", error.get("code"), error.toString());
		return (String) error.get("message");
	}
}
