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
	private record Bind(World w, Province town, Realm owner, Province away) {
	}

	private static final class Found {
		static final LoreBridgeTest.Found<Bind> IT = find("a capital with paid troubles here and away", 120,
				LoreBindTest::bind);
	}

	@Test
	void workIsTakenResolvedWithoutPayAndClaimedOnlyWhereThePayerIs() throws Exception {
		try (Engine engine = engine(tempDb("lore-bind-work"))) {
			Bind k = Found.IT.it();
			String campaign = at(engine);
			Trouble t = paid(k.w(), k.town());
			String id = lead(k.town(), t), owner = k.owner().name;
			Map<String, Object> lead = leads(engine, campaign, 0).stream().filter(l -> id.equals(l.get("id")))
					.findFirst().orElseThrow();
			int bounty = (int) lead.get("pay");
			Map<String, Object> took = act(engine, campaign, Map.of("deed", "take", "lead", id));
			String quest = (String) took.get("quest");
			assertEquals("report to " + lead.get("holder") + " at " + k.town().name, took.get("report"));
			assertEquals(List.of(what(k.w(), k.town(), t), "ACCEPTED"),
					List.of(quest(engine, quest).get("title"), quest(engine, quest).get("status")));
			assertEquals("Lead " + id + " is already taken.",
					refused(engine, campaign, Map.of("deed", "take", "lead", id)));

			int treasury = treasury(engine, campaign, owner);
			long purse = purse(engine, campaign);
			Map<String, Object> resolved = act(engine, campaign,
					Map.of("deed", "resolve", "quest", quest, "how", "fought"));
			assertTrue(lines(resolved.get("events")).getFirst().endsWith(" (fought)."), resolved.toString());
			assertEquals(List.of(treasury, purse, 0), List.of(treasury(engine, campaign, owner),
					purse(engine, campaign), standing(engine, campaign, owner)));
			assertFalse(leads(engine, campaign, RANGE).stream().anyMatch(l -> id.equals(l.get("id"))));
			RpgException completed = assertThrows(RpgException.class, () -> engine.narrative().upsert(op(), campaign,
					"QUEST", quest, Map.of("status", "COMPLETED"), null));
			assertTrue(completed.getMessage().contains("report to " + lead.get("holder")), completed.getMessage());

			Trouble far = paid(k.w(), k.away());
			Realm payer = k.w().realm(k.away().owner);
			act(engine, campaign, Map.of("deed", "resolve", "lead", lead(k.away(), far), "how", "driven off"));
			Map<String, Object> reeve = view(engine, campaign,
					Map.of("of", "who", "role", "reeve", "place", k.away().name));
			assertEquals(
					"Report to " + reeve.get("known_as") + ", " + reeve.get("office") + " at " + k.away().name
							+ (payer.capital == k.away().id ? "" : " or " + k.w().provinces[payer.capital].name) + ".",
					refused(engine, campaign, Map.of("deed", "claim", "lead", lead(k.away(), far))));

			Map<String, Object> claimed = act(engine, campaign, Map.of("deed", "claim", "quest", quest));
			assertEquals(Map.of("gp", bounty, "owed", bounty, "from", owner), claimed.get("pay"));
			assertEquals(List.of(treasury - bounty, purse + bounty * GP, 5 * t.severity(), "COMPLETED"),
					List.of(treasury(engine, campaign, owner), purse(engine, campaign),
							standing(engine, campaign, owner), quest(engine, quest).get("status")));
			assertTrue(
					refused(engine, campaign, Map.of("deed", "claim", "quest", quest)).startsWith("Nothing is owed"));
			assertARebuildMatches(engine, campaign);
			assertEquals(List.of(), audit(engine, campaign));
		}
	}

	@Test
	void aShortPayerPaysWhatItHoldsAndDirectWorkIsRefused() throws Exception {
		try (Engine engine = engine(tempDb("lore-bind-short"))) {
			Bind k = Found.IT.it();
			String campaign = at(engine);
			Trouble t = paid(k.w(), k.town());
			String owner = k.owner().name;
			assertEquals(
					"Work is no longer recorded directly: take the lead, resolve it where it is done and claim the "
							+ "pay where the payer is (world:ACT take, resolve, claim).",
					refused(engine, campaign, Map.of("deed", "settle", "province", k.town().name)));
			int bounty = (int) leads(engine, campaign, 0).stream().filter(l -> lead(k.town(), t).equals(l.get("id")))
					.findFirst().orElseThrow().get("pay");
			act(engine, campaign, Map.of("deed", "resolve", "lead", lead(k.town(), t), "how", "bought off"));
			for (int left = treasury(engine, campaign, owner); left >= bounty; left = treasury(engine, campaign,
					owner)) {
				act(engine, campaign, Map.of("seen", true, "known_as", "company", "deed", "rob", "realm", owner, "coin",
						Math.min(500, left - bounty / 2)));
			}
			int held = treasury(engine, campaign, owner);
			Map<String, Object> claimed = act(engine, campaign, Map.of("deed", "claim", "lead", lead(k.town(), t)));
			assertEquals(Map.of("gp", held, "owed", bounty, "from", owner), claimed.get("pay"));
			assertTrue(lines(claimed.get("events")).getFirst()
					.endsWith(" was paid " + held + " gp by " + owner + ", short of " + (bounty - held) + "."));
		}
	}

	@Test
	void aTroubleThatFadesOvertakesItsQuestAndADroppedBountyCostsStanding() throws Exception {
		try (Engine engine = engine(tempDb("lore-bind-overtaken"))) {
			Bind k = Found.IT.it();
			String campaign = at(engine);
			int before = standing(engine, campaign, k.owner().name);
			String dropped = (String) act(engine, campaign,
					Map.of("deed", "take", "lead", lead(k.town(), paid(k.w(), k.town())))).get("quest");
			engine.narrative().upsert(op(), campaign, "QUEST", dropped, Map.of("status", "ABANDONED"), null);
			assertEquals(before, standing(engine, campaign, k.owner().name));
			engine.sessions().advanceTime(op(), campaign, MINUTES_PER_DAY, "a day");
			assertEquals(before - 5, standing(engine, campaign, k.owner().name));

			String away = lead(k.away(), paid(k.w(), k.away()));
			String quest = (String) act(engine, campaign, Map.of("deed", "take", "lead", away)).get("quest");
			List<?> consequences = List.of();
			for (int m = 0; m < 60 && !quest(engine, quest).containsKey("summary"); m++) {
				consequences = (List<?>) engine.sessions().advanceTime(op(), campaign, MINUTES_PER_MONTH, "a month")
						.get("consequences");
			}
			String overtaken = (String) quest(engine, quest).get("summary");
			assertTrue(overtaken.startsWith("Overtaken: ") && consequences.contains(overtaken),
					consequences.toString());
			assertEquals("Nothing is owed: that work is overtaken. " + overtaken,
					refused(engine, campaign, Map.of("deed", "claim", "quest", quest)));
		}
	}

	@Test
	void aPersonMetIsABoundCharacterAndDeathCrossesBothWays() throws Exception {
		try (Engine engine = engine(tempDb("lore-bind-meet"))) {
			Bind k = Found.IT.it();
			String campaign = at(engine);
			Person ruler = k.w().person(k.owner().ruler);
			Map<String, Object> met = act(engine, campaign, Map.of("deed", "meet", "person", ruler.name));
			String character = (String) met.get("character");
			assertEquals(List.of(ruler.name, (long) ruler.age(k.w().month)),
					List.of(sheet(engine, character, "name"), ((Number) sheet(engine, character, "age")).longValue()));
			assertEquals(character,
					act(engine, campaign, Map.of("deed", "meet", "person", ruler.name)).get("character"));
			RpgException named = assertThrows(RpgException.class, () -> engine.runtime().materialize(op(), campaign,
					"srd5e:creature/guard", ruler.name, null, null, null, null, false));
			assertEquals(ErrorCode.OPERATION_NOT_ALLOWED, named.code());
			List<Person> kin = k.owner().kin.stream().map(k.w()::person).filter(p -> p.alive).toList();
			String bound = (String) act(engine, campaign, Map.of("deed", "meet", "person", "person:" + kin.get(0).id))
					.get("character");
			act(engine, campaign,
					Map.of("seen", true, "known_as", "company", "deed", "slay", "person", "person:" + kin.get(0).id));
			assertEquals("ALIVE", sheet(engine, bound, "life_state"));
			advanceMonths(engine, campaign, 1);
			assertEquals("DEAD", sheet(engine, bound, "life_state"));

			String other = (String) act(engine, campaign, Map.of("deed", "meet", "person", "person:" + kin.get(1).id))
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
			List<?> consequences = (List<?>) engine.sessions()
					.advanceTime(op(), campaign, MINUTES_PER_MONTH + day * MINUTES_PER_DAY, "a month")
					.get("consequences");
			assertTrue(consequences.contains(line(engine, campaign, w, found.it())), consequences.toString());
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

	private static String at(Engine engine) {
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

	private static String pc(Engine engine, String campaign) {
		return Ref.of(Ref.CHARACTER,
				engine.db().read(tx -> tx.queryOne(
						"SELECT character_id FROM player_control_assignment WHERE campaign_id = ? AND active = 1",
						Ref.id(campaign, Ref.CAMPAIGN))).orElseThrow().lng("character_id"));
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
		return (int) view(engine, campaign, Map.of("of", "realm", "ref", realm)).get("standing");
	}

	private static List<?> audit(Engine engine, String campaign) {
		return (List<?>) view(engine, campaign, Map.of("of", "audit")).get("unmatched");
	}

	private static String lead(Province p, Trouble t) {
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
	private static Trouble paid(World w, Province p) {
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
					|| w.armies.stream().anyMatch(a -> a.leader == owner.ruler)) {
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
