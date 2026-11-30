package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lore.ground.Ground;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import lore.bridge.Worlds;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.ErrorCode;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;

/** Code design stage 5a, section 9: bind and hook, through the engine. */
class LoreBindTest {
	private static final int RANGE = 12, TROUBLE_DAYS = 8, MINUTES_PER_MONTH = DAYS_PER_MONTH * MINUTES_PER_DAY,
			GP = 100;

	/**
	 * A capital of a landed realm whose ruler is at home, with two kin, and a trouble its realm
	 * pays for; and a province in reach whose trouble another realm pays for.
	 */
	record Bind(World w, Province town, Realm owner, Province away) {
	}

	static final class Found {
		static final LoreBridgeTest.Found<Bind> IT = find("a capital with paid troubles here and away", 120,
				LoreBindTest::bind);
	}

	/**
	 * Code design kernel, A3 row 3 and A5: work promised is a quest; ending the den pays nothing;
	 * the reeve pays when she knows it done and the band is before her, and not elsewhere.
	 */
	@Test
	void workIsPromisedDoneAndPaidWhereTheHolderKnowsIt() throws Exception {
		try (Engine engine = engine(tempDb("lore-bind-work"))) {
			Bind k = Found.IT.it();
			String campaign = at(engine);
			Trouble t = paid(k.w(), k.town());
			String id = lead(k.town(), t), owner = k.owner().name;
			int bounty = n(leads(engine, campaign, 0).stream().filter(l -> id.equals(l.get("id"))).findFirst()
					.orElseThrow().get("pay"));
			String quest = (String) act(engine, campaign,
					Map.of("deed", "promise", "to", "reeve", "what", id, "judged", "willing")).get("quest");
			assertEquals(List.of(what(k.w(), k.town(), t), "ACCEPTED"),
					List.of(quest(engine, quest).get("title"), quest(engine, quest).get("status")));
			int treasury = treasury(engine, campaign, owner);
			long purse = purse(engine, campaign);
			go(engine, campaign, outside(engine, campaign, k.w(), k.town()));
			String done = rout(engine, campaign, id).getFirst();
			assertTrue(done.endsWith(" (fought)."), done);
			assertEquals(List.of(treasury, purse, 0), List.of(treasury(engine, campaign, owner),
					purse(engine, campaign), standing(engine, campaign, owner)));
			assertFalse(leads(engine, campaign, RANGE).stream().anyMatch(l -> id.equals(l.get("id"))));
			RpgException completed = assertThrows(RpgException.class, () -> engine.narrative().upsert(op(), campaign,
					"QUEST", quest, Map.of("status", "COMPLETED"), null));
			assertTrue(completed.getMessage().contains("when its holder has paid"), completed.getMessage());

			go(engine, campaign, ref(engine, campaign, "p" + k.town().id + "/town"));
			Map<String, Object> told = act(engine, campaign, Map.of("deed", "tell", "to", "reeve", "what", done));
			assertEquals(List.of("The band was paid " + bounty + " gp by " + owner + " for " + id + "."),
					told.get("then"));
			assertEquals(List.of(treasury - bounty, purse + bounty * GP, 5 * t.severity(), "COMPLETED"),
					List.of(treasury(engine, campaign, owner), purse(engine, campaign),
							standing(engine, campaign, owner), quest(engine, quest).get("status")));
			assertNull(act(engine, campaign, Map.of("deed", "tell", "to", "reeve", "what", done)).get("then"));
			assertARebuildMatches(engine, campaign);
			assertEquals(List.of(), audit(engine, campaign));
		}
	}

	/**
	 * A payer short of coin pays what it holds and owes the rest; an old deed's name is no deed.
	 */
	@Test
	void aShortPayerPaysWhatItHoldsAndAnOldDeedIsNoDeed() throws Exception {
		try (Engine engine = engine(tempDb("lore-bind-short"))) {
			Bind k = Found.IT.it();
			String campaign = at(engine);
			Trouble t = paid(k.w(), k.town());
			String owner = k.owner().name, id = lead(k.town(), t);
			assertTrue(LoreAnswerTest
					.error(tools(engine).world("ACT", campaign, op(), Map.of("deed", "settle", "to", k.town().name)))
					.contains("give, take, harm, promise or tell"));
			int bounty = n(leads(engine, campaign, 0).stream().filter(l -> id.equals(l.get("id"))).findFirst()
					.orElseThrow().get("pay"));
			go(engine, campaign, outside(engine, campaign, k.w(), k.town()));
			String done = rout(engine, campaign, id).getFirst();
			for (int left = treasury(engine, campaign, owner); left >= bounty; left = treasury(engine, campaign,
					owner)) {
				act(engine, campaign, Map.of("deed", "take", "to", owner, "coin",
						Math.min(500, left - bounty / 2) + " gp", "by", "force"));
			}
			int held = treasury(engine, campaign, owner);
			go(engine, campaign, ref(engine, campaign, "p" + k.town().id + "/town"));
			Map<String, Object> told = act(engine, campaign, Map.of("deed", "tell", "to", "reeve", "what", done));
			assertEquals(List.of("The band was paid " + held + " gp by " + owner + " for " + id + ", short of "
					+ (bounty - held) + " gp."), told.get("then"));
		}
	}

	/** A promise broken costs regard by the holder's nature; work others end is done by others. */
	@Test
	void aBrokenWordCostsRegardAndWorkOthersEndIsOvertaken() throws Exception {
		try (Engine engine = engine(tempDb("lore-bind-overtaken"))) {
			Bind k = Found.IT.it();
			String campaign = at(engine);
			int before = standing(engine, campaign, k.owner().name);
			String id = lead(k.town(), paid(k.w(), k.town()));
			act(engine, campaign, Map.of("deed", "promise", "to", "reeve", "what", id, "judged", "willing"));
			act(engine, campaign, Map.of("deed", "promise", "to", "reeve", "what", id, "terms", "break"));
			List<String> rules = lore.bridge.Worlds.rules(k.w(), k.town().id, "reeve");
			assertEquals(
					before - (rules.contains("does not forgive a broken bargain") ? 15
							: rules.contains("lets a slight pass once") ? 5 : 10),
					standing(engine, campaign, k.owner().name));

			go(engine, campaign, ref(engine, campaign, "p" + k.away().id + "/town"));
			String away = lead(k.away(), paid(k.w(), k.away()));
			act(engine, campaign, Map.of("deed", "promise", "to", "reeve", "what", away, "judged", "willing"));
			List<String> said = List.of();
			for (int m = 0; m < 60 && said.stream().noneMatch(l -> l.startsWith("Overtaken: ")); m++) {
				said = lines(engine.sessions().advanceTime(op(), campaign, MINUTES_PER_MONTH, "a month")
						.get("consequences"));
			}
			assertTrue(said.stream().anyMatch(l -> l.startsWith("Overtaken: ")), said.toString());
			assertTrue(lines(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("open"))
					.contains(away + ": done by others; nothing is owed"));
		}
	}

	@Test
	void aPersonMetIsABoundCharacterAndDeathCrossesBothWays() throws Exception {
		try (Engine engine = engine(tempDb("lore-bind-meet"))) {
			Bind k = Found.IT.it();
			String campaign = at(engine);
			Person ruler = k.w().person(k.owner().ruler);
			Map<String, Object> met = act(engine, campaign, Map.of("deed", "meet", "to", ruler.name));
			String character = (String) met.get("character");
			assertEquals(List.of(ruler.name, (long) ruler.age(k.w().month)),
					List.of(sheet(engine, character, "name"), ((Number) sheet(engine, character, "age")).longValue()));
			assertEquals(character, act(engine, campaign, Map.of("deed", "meet", "to", ruler.name)).get("character"));
			RpgException named = assertThrows(RpgException.class, () -> engine.runtime().materialize(op(), campaign,
					"srd5e:creature/guard", ruler.name, null, null, null, null, false));
			assertEquals(ErrorCode.OPERATION_NOT_ALLOWED, named.code());
			List<Person> kin = k.owner().kin.stream().map(k.w()::person).filter(p -> p.alive).toList();
			String bound = (String) act(engine, campaign, Map.of("deed", "meet", "to", "person:" + kin.get(0).id))
					.get("character");
			act(engine, campaign, Map.of("deed", "harm", "to", "person:" + kin.get(0).id));
			assertEquals("ALIVE", sheet(engine, bound, "life_state"));
			advanceMonths(engine, campaign, 1);
			assertEquals("DEAD", sheet(engine, bound, "life_state"));

			String other = (String) act(engine, campaign, Map.of("deed", "meet", "to", "person:" + kin.get(1).id))
					.get("character");
			engine.runtime().applyRuntimeChange(op(), campaign, other,
					Map.of("kind", "DAMAGE", "amount", 1000, "reason", "a fall"));
			engine.encounters().start(op(), campaign,
					map("party", List.of(pc(engine, campaign)), "foes", List.of(character)), null, null, null, null,
					null);
			engine.runtime().applyRuntimeChange(op(), campaign, character,
					Map.of("kind", "DAMAGE", "amount", 1000, "reason", "a blade"));
			Map<String, Object> realm = view(engine, campaign, Map.of("of", "realm", "ref", k.owner().name));
			List<String> events = lines(realm.get("events"));
			assertFalse(lines(realm.get("known")).contains(k.owner().name + " is ruled by " + ruler.name),
					realm.toString());
			assertTrue(events.stream().anyMatch(l -> l.endsWith(": " + kin.get(1).name + " was slain.")),
					events.toString());
			assertTrue(events.stream().anyMatch(l -> l.endsWith(": A band led by Solo slew " + ruler.name + ".")),
					events.toString());

			assertEquals(List.of(), audit(engine, campaign));
		}
	}

	@Test
	void aMonthPassingTellsTheLocalEventsOfItsMonth() throws Exception {
		LoreBridgeTest.Found<Event> found = find("an event of the month naming a town", 12,
				w -> w.log
						.events().stream().filter(e -> e.month() == w.month && !e.minor()
								&& !e.namedProvinces().isEmpty() && !w.provinces[e.namedProvinces().getFirst()].wild())
						.findFirst().orElse(null));
		try (Engine engine = engine(tempDb("lore-bind-advance"))) {
			World w = found.world();
			String campaign = campaign(engine, found.seed(), w.provinces[found.it().namedProvinces().getFirst()].name);
			advanceMonths(engine, campaign, found.months() - 1);
			// Within a day the hook does no world work: with no transaction any work would fail.
			assertEquals(List.of(), lore.bridge.Bridge.onClockAdvance(null, Ref.id(campaign, Ref.CAMPAIGN), 60, 65));
			// A local event is told on its own day of the month (code design stage 8, section 3).
			int day = w.log.events().indexOf(found.it()) % DAYS_PER_MONTH;
			Map<String, Object> stride = ok(
					LoreSecondNowTest.rest(engine, campaign, MINUTES_PER_MONTH + day * MINUTES_PER_DAY));
			assertTrue(LoreDeedTest.lines(stride.get("heard_near")).contains(line(engine, campaign, w, found.it())),
					stride.toString());
		}
	}

	@Test
	void theWorldsOwnSetupAndRecordsAreRefusedAndItsTownsTellTheirFacts() throws Exception {
		try (Engine engine = engine(tempDb("lore-bind-setup"))) {
			Bind k = Found.IT.it();
			String campaign = draft(engine, Found.IT.seed(), k.town().name, null);
			engine.campaigns().updateSetup(op(), campaign, null,
					map("adventure", map("premise", "x", "opening_location", k.town().name, "immediate_goal", "survive",
							"factions", List.of(map("name", "The Guild")))));
			assertTrue(engine.campaigns().validateSetup(campaign).toString().contains("adventure.factions"));
			engine.campaigns().updateSetup(op(), campaign, null, map("adventure", map("premise", "x",
					"opening_location", k.town().name, "immediate_goal", "survive", "factions", null)));
			engine.campaigns().commitSetup(op(), campaign, null);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			assertEquals((long) fresh(Found.IT.seed(), 0).living().size(),
					(long) engine.db().read(tx -> tx.count("SELECT COUNT(*) FROM faction WHERE campaign_id = ?", cid)));
			RpgException event = assertThrows(RpgException.class, () -> engine.narrative().upsert(op(), campaign,
					"WORLD_EVENT", null, Map.of("title", "A comet"), null));
			assertEquals("The world decides this: see world:VIEW.", event.getMessage());
			String town = ref(engine, campaign, "p" + k.town().id + "/town");
			assertThrows(RpgException.class, () -> engine.world().materialize(op(), campaign, null,
					map("name", "Newtown", "kind", "SETTLEMENT", "parent", town), null));
			assertEquals(true, engine.world()
					.materialize(op(), campaign, null, map("name", "The Inn", "kind", "BUILDING", "parent", town), null)
					.get("created"));
			Map<?, ?> facts = (Map<?, ?>) engine.world().materialize(op(), campaign, town, map(), null).get("world");
			assertEquals(List.of(k.town().name, k.owner().name), List.of(facts.get("place"), facts.get("held_by")));

			String what = (String) leads(engine, campaign, RANGE).getFirst().get("cause");
			engine.narrative().upsert(op(), campaign, "QUEST", null, Map.of("title", what), null);
			assertEquals(1, audit(engine, campaign).size(), audit(engine, campaign).toString());
		}
	}

	/** A place of the province out of its town. */
	static String outside(Engine engine, String campaign, World w, Province p) {
		return ref(engine, campaign, Ground.places(w, p.id).stream().filter(x -> x.kind() != lore.ground.PlaceKind.TOWN)
				.findFirst().orElseThrow().key());
	}

	static String at(Engine engine) {
		String campaign = campaign(engine, Found.IT.seed(), Found.IT.it().town().name);
		advanceMonths(engine, campaign, Found.IT.months());
		return campaign;
	}

	private static Map<String, Object> quest(Engine engine, String quest) {
		return engine.db().read(
				tx -> se.hirt.mcp.rpg.narrative.NarrativeService.questView(tx.get("quest", Ref.id(quest, "quest"))));
	}

	private static Object sheet(Engine engine, String character, String column) {
		return engine.db().read(tx -> tx.get("character", Ref.id(character, Ref.CHARACTER))).get(column);
	}

	static String pcRef(Engine engine, String campaign) {
		return pc(engine, campaign);
	}

	private static String pc(Engine engine, String campaign) {
		return Ref.of(Ref.CHARACTER,
				engine.db().read(tx -> tx.queryOne(
						"SELECT character_id FROM player_control_assignment WHERE campaign_id = ? AND active = 1",
						Ref.id(campaign, Ref.CAMPAIGN))).orElseThrow().lng("character_id"));
	}

	/** What the cash flows named so have paid, in copper. */
	static long paid(Engine engine, String named) {
		return engine
				.db().read(
						tx -> tx.count(
								"SELECT COALESCE(SUM(r.amount_cp), 0) FROM cash_flow_run r JOIN cash_flow "
										+ "f ON f.id = r.cash_flow_id WHERE f.name LIKE ? AND r.status = 'PAID'",
								named + "%"));
	}

	static long purse(Engine engine, String campaign) {
		return engine.db()
				.read(tx -> tx.queryOne(
						"SELECT c.money_cp FROM character c JOIN player_control_assignment a"
								+ " ON a.character_id = c.id WHERE a.campaign_id = ? AND a.active = 1",
						Ref.id(campaign, Ref.CAMPAIGN)))
				.orElseThrow().lng("money_cp");
	}

	private static int standing(Engine engine, String campaign, String realm) {
		return Worlds.standing(engine.db(), Ref.id(campaign, Ref.CAMPAIGN), realm);
	}

	private static List<?> audit(Engine engine, String campaign) {
		return (List<?>) view(engine, campaign, Map.of("of", "audit")).get("unmatched");
	}

	static String lead(Province p, Trouble t) {
		return (t.kind() == TroubleKind.FEUD ? "order" : "safety") + ":p" + p.id + ":settle-"
				+ t.kind().name().toLowerCase();
	}

	private static String what(World w, Province p, Trouble t) {
		String began = ChronicleText.of(w, new Event.TroubleBegan(t.since(), p.id, t.kind(), t.severity()));
		return t.kind() == TroubleKind.FEUD ? began.substring(0, began.length() - 1) + ": to settle it, either way."
				: began;
	}

	/**
	 * The province's first trouble, where its owner's treasury is not thin and pays it whole, or
	 * null.
	 */
	static Trouble paid(World w, Province p) {
		Realm r = w.realm(p.owner);
		return r == null ? null : Troubles.of(p).stream()
				.filter(x -> r.treasury >= 3 * Math.max(r.income, 40 * (x.severity() + 1))).findFirst().orElse(null);
	}

	private static Bind bind(World w) {
		int[][] days = Ground.days(w);
		for (Province t : w.provinces) {
			Realm owner = w.realm(t.owner);
			if (t.wild() || owner == null || !owner.kind.landed() || owner.capital != t.id || paid(w, t) == null
					|| Troubles.of(t).size() > 1 || owner.kin.stream().filter(id -> w.person(id).alive).count() < 2
					|| w.armies.stream().anyMatch(a -> a.leader == owner.ruler)
					|| Ground.places(w, t.id).stream().noneMatch(s -> s.kind() != lore.ground.PlaceKind.TOWN
							&& s.cause() != World.NONE && !Worlds.things(w, s).isEmpty())) {
				continue;
			}
			// The nearest such province whose trouble's news has come (8 road days, two months), with no
			// more troubles in reach than leads list (five of a kind).
			Province away = Arrays.stream(w.provinces)
					.filter(p -> p.id != t.id && days[t.id][p.id] <= TROUBLE_DAYS && paid(w, p) != null
							&& paid(w, p).since() < w.month - 1 && w.realm(p.owner).capital != t.id)
					.min(java.util.Comparator.comparingInt(p -> days[t.id][p.id])).orElse(null);
			if (away != null && Arrays.stream(w.provinces).filter(q -> days[t.id][q.id] <= days[t.id][away.id])
					.mapToInt(q -> Troubles.of(q).size()).sum() > 5) {
				continue;
			}
			if (away != null) {
				return new Bind(w, t, owner, away);
			}
		}
		return null;
	}
}
