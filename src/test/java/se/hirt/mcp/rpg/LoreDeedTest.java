package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import java.util.List;
import java.util.Map;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.persistence.Database;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.GameTime;

/** Code design stage 3, section 5: news, leads and deeds, through the engine. */
class LoreDeedTest {
	private static final int MINUTES_PER_DAY = 1440;

	@Test
	void newsArrivesByRoadAndLocalEventsAtOnce() throws Exception {
		try (Engine engine = engine(tempDb("lore-news"))) {
			// On seed 1, plague strikes Marorn on day 0 of the campaign's first month, 6 road days from Coranmund.
			String campaign = campaign(engine, 1, "Coranmund");
			String plague = "Y201 M1: Plague struck Marorn.";
			assertTrue(lines(view(engine, campaign, Map.of("of", "province", "ref", "Marorn")).get("events"))
					.contains(plague));
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			long clock = engine.db().read(tx -> GameTime.currentSeq(tx, cid));
			engine.sessions().advanceTime(op(), campaign, (int) (6 * MINUTES_PER_DAY - clock - 1), "almost");
			assertFalse(news(engine, campaign).contains(plague));
			engine.sessions().advanceTime(op(), campaign, 1, "arrived");
			assertTrue(news(engine, campaign).contains(plague));
		}
	}

	@Test
	void leadsNearThePartyAreOffered() throws Exception {
		try (Engine engine = engine(tempDb("lore-leads"))) {
			// On seed 12, a year into the campaign, these stand within 11 road days of Baligar.
			String campaign = baligar(engine);
			World w = fresh(12, 13);
			Place lair = Ground.places(w, province(w, "Tamwick")).stream().filter(p -> p.kind() == PlaceKind.LAIR)
					.findFirst().orElseThrow();
			List<Map<String, Object>> leads = leads(engine, campaign, 11);
			assertTrue(leads.contains(Map.of("kind", "lair", "where", "Tamwick", "place",
					ref(engine, campaign, lair.key()), "days", 6, "who", "Kingdom of Nibwick", "what",
					"A lair of tier 4 troubles Tamwick.", "stake", 120, "standing", 0)));
			assertTrue(leads.contains(Map.of("kind", "hire", "where", "Todlow", "place",
					ref(engine, campaign, "p" + province(w, "Todlow") + "/town"), "days", 10, "who",
					"Kingdom of Todlow", "what", "Kingdom of Todlow is hiring against Kingdom of Nibwick.", "stake", 40,
					"standing", 0)));
			assertTrue(leads.contains(Map.of("kind", "siege", "where", "Nibwick", "place",
					ref(engine, campaign, "p" + province(w, "Nibwick") + "/town"), "days", 11, "who",
					"Kingdom of Nibwick", "what", "Kingdom of Todlow besieges Nibwick, month 1.")));
			assertEquals(Map.of("kind", "delve", "where", "Thrgrim", "place", thrgrimRuins(engine, campaign), "days", 3,
					"what", "Ruins of Thrgrim: Thrgrim fell to the Krulg Horde and was sacked in the year 93.", "stake",
					3), leads.getFirst());
			assertFalse(leads(engine, campaign, 10).stream().anyMatch(l -> l.get("kind").equals("siege")));
		}
	}

	@Test
	void eachDeedChangesWhatItSaysAndEachBoundRefuses() throws Exception {
		try (Engine engine = engine(tempDb("lore-deeds"))) {
			String campaign = baligar(engine);
			Map<String, Object> cleared = act(engine, campaign, Map.of("deed", "clear_lair", "province", "Tamwick"));
			assertEquals(List.of("a lair of tier 3, devastation wasted (54)", "Kingdom of Nibwick: 5"),
					List.of(cleared.get("now"), cleared.get("standing")));
			assertEquals("A lair can be cleared once per province per month.",
					refused(engine, campaign, Map.of("deed", "clear_lair", "province", "Tamwick")));

			int treasury = treasury(engine, campaign);
			assertEquals("treasury " + (treasury + 500),
					act(engine, campaign, Map.of("deed", "pay", "realm", "Kingdom of Nordal", "coin", 500)).get("now"));
			assertEquals("treasury " + (treasury + 400),
					act(engine, campaign, Map.of("deed", "rob", "realm", "Kingdom of Nordal", "coin", 100)).get("now"));
			assertEquals(treasury + 400, treasury(engine, campaign));
			assertEquals("coin must be 1 to 2000.",
					refused(engine, campaign, Map.of("deed", "pay", "realm", "Kingdom of Nordal", "coin", 2001)));
			assertEquals("coin must be 1 to 500.",
					refused(engine, campaign, Map.of("deed", "rob", "realm", "Kingdom of Nordal", "coin", 501)));

			assertEquals("unrest restless (21)",
					act(engine, campaign, Map.of("deed", "stir", "province", "Baligar", "amount", 20)).get("now"));
			assertEquals("The province must be the party's or a neighbour of it.",
					refused(engine, campaign, Map.of("deed", "stir", "province", "Tamwick", "amount", 5)));
			assertEquals("amount must be -20 to 20.",
					refused(engine, campaign, Map.of("deed", "stir", "province", "Baligar", "amount", 21)));

			assertEquals("besieged by Kingdom of Todlow, month 0",
					act(engine, campaign, Map.of("deed", "siege", "province", "Nibwick", "months", -3)).get("now"));
			assertEquals("Baligar is not under siege.",
					refused(engine, campaign, Map.of("deed", "siege", "province", "Baligar", "months", 1)));
			assertEquals("months must be -3 to 3.",
					refused(engine, campaign, Map.of("deed", "siege", "province", "Nibwick", "months", 4)));

			String ruins = thrgrimRuins(engine, campaign);
			act(engine, campaign, Map.of("deed", "empty_site", "place", ruins));
			assertFalse(leads(engine, campaign, 11).stream().anyMatch(l -> ruins.equals(l.get("place"))));

			assertEquals("Baldal must be in the party's province.",
					refused(engine, campaign, Map.of("deed", "slay", "person", "Baldal")));
			assertEquals("delta must be -20 to 20.", refused(engine, campaign,
					Map.of("deed", "standing", "realm", "Kingdom of Nordal", "delta", 21, "reason", "x")));
		}
	}

	@Test
	void slayingARulerInThePartysProvinceBringsASuccession() throws Exception {
		try (Engine engine = engine(tempDb("lore-slay"))) {
			String campaign = campaign(engine, 1, null);
			Realm realm = capitalRealm(engine, campaign);
			String ruler = fresh(1, 1).person(realm.ruler).name;
			List<String> events = lines(act(engine, campaign, Map.of("deed", "slay", "person", ruler)).get("events"));
			assertTrue(events.getFirst().startsWith("Y201 M1: " + ruler + " of " + realm.name + " died aged "),
					events.toString());
			assertTrue(lines(view(engine, campaign, Map.of("of", "history", "ref", realm.name)).get("lines"))
					.containsAll(events));
			assertFalse(view(engine, campaign, Map.of("of", "realm", "ref", realm.name)).get("ruler").toString()
					.contains(ruler));
		}
	}

	@Test
	void aRebuildFromTheRowsReplaysTheDeeds() throws Exception {
		try (Engine engine = engine(tempDb("lore-replay"))) {
			String campaign = campaign(engine, 1, null);
			Realm realm = capitalRealm(engine, campaign);
			act(engine, campaign, Map.of("deed", "slay", "person", fresh(1, 1).person(realm.ruler).name));
			engine.sessions().advanceTime(op(), campaign, 120 * MINUTES_PER_DAY, "four months");
			act(engine, campaign, Map.of("deed", "pay", "realm", realm.name, "coin", 2000));
			engine.sessions().advanceTime(op(), campaign, 120 * MINUTES_PER_DAY, "four months");
			act(engine, campaign, Map.of("deed", "stir", "province", town(engine, campaign), "amount", 20));
			engine.sessions().advanceTime(op(), campaign, 120 * MINUTES_PER_DAY, "four months");
			advanceYears(engine, campaign, 1);
			Map<String, Object> cached = view(engine, campaign, Map.of("of", "map"));
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			// A new revision on the row makes the next read rebuild the world from the rows.
			engine.db().mutate(Database.Mutation.of("rebuild_fixture", cid, op(), "GM", null), tx -> {
				Row row = tx.queryOne("SELECT * FROM lore_world WHERE campaign_id = ?", cid).orElseThrow();
				tx.update("lore_world", row.id(), Map.of("revision", row.lng("revision") + 1));
				return Map.of();
			});
			assertEquals(List.of(), warnings(engine, campaign), "the replay's log hash differs");
			assertEquals(cached, view(engine, campaign, Map.of("of", "map")));
		}
	}

	@Test
	void restoringACheckpointRemovesTheDeed() throws Exception {
		try (Engine engine = engine(tempDb("lore-deed-rewind"))) {
			String campaign = baligar(engine);
			int treasury = treasury(engine, campaign);
			String checkpoint = (String) engine.checkpoints().create(op(), campaign, "before").get("checkpoint");
			act(engine, campaign, Map.of("deed", "pay", "realm", "Kingdom of Nordal", "coin", 300));
			engine.checkpoints().restore(op(), campaign, checkpoint, "back");
			assertEquals(0L, (long) engine.db().read(tx -> tx.count("SELECT COUNT(*) FROM lore_deed")));
			assertEquals(treasury, treasury(engine, campaign));
		}
	}

	@Test
	void standingIsTheSumOfTheDeedsAndALairCountsOnce() throws Exception {
		try (Engine engine = engine(tempDb("lore-standing"))) {
			String campaign = baligar(engine);
			act(engine, campaign,
					Map.of("deed", "standing", "realm", "Kingdom of Nordal", "delta", 10, "reason", "a rescue"));
			act(engine, campaign,
					Map.of("deed", "standing", "realm", "Kingdom of Nordal", "delta", -3, "reason", "a slight"));
			act(engine, campaign, Map.of("deed", "clear_lair", "province", "Tamwick"));
			assertEquals(7, view(engine, campaign, Map.of("of", "realm", "ref", "Kingdom of Nordal")).get("standing"));
			assertEquals(5, view(engine, campaign, Map.of("of", "realm", "ref", "Kingdom of Nibwick")).get("standing"));
			assertTrue(leads(engine, campaign, 11).stream()
					.anyMatch(l -> l.get("kind").equals("lair") && l.get("standing").equals(5)));
		}
	}

	/** The realm whose capital the campaign opened in, as the world had it in the first month. */
	private static Realm capitalRealm(Engine engine, String campaign) {
		World w = fresh(1, 1);
		Realm realm = w.realm(w.provinces[province(w, town(engine, campaign))].owner);
		assertEquals(town(engine, campaign), w.provinces[realm.capital].name);
		return realm;
	}

	private static String baligar(Engine engine) {
		String campaign = campaign(engine, 12, "Baligar");
		advanceYears(engine, campaign, 1);
		return campaign;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> leads(Engine engine, String campaign, int days) {
		return (List<Map<String, Object>>) view(engine, campaign, Map.of("of", "leads", "days", days)).get("leads");
	}

	private static int treasury(Engine engine, String campaign) {
		return (int) view(engine, campaign, Map.of("of", "realm", "ref", "Kingdom of Nordal")).get("treasury");
	}

	private static String thrgrimRuins(Engine engine, String campaign) {
		World w = fresh(12, 13);
		Place ruins = Ground.places(w, province(w, "Thrgrim")).stream().filter(p -> p.kind() == PlaceKind.RUIN)
				.findFirst().orElseThrow();
		return ref(engine, campaign, ruins.key());
	}

	private static String ref(Engine engine, String campaign, String key) {
		return Ref.of(Ref.LOCATION, place(engine, Ref.id(campaign, Ref.CAMPAIGN), key));
	}

	private static List<String> news(Engine engine, String campaign) {
		return ((List<?>) view(engine, campaign, Map.of("of", "here")).get("news")).stream()
				.map(n -> (String) ((Map<?, ?>) n).get("text")).toList();
	}

	private static List<String> lines(Object list) {
		return ((List<?>) list).stream().map(Object::toString).toList();
	}

	private static Map<String, Object> view(Engine engine, String campaign, Map<String, Object> params) {
		return ok(tools(engine).world("VIEW", campaign, null, params));
	}

	private static Map<String, Object> act(Engine engine, String campaign, Map<String, Object> params) {
		return ok(tools(engine).world("ACT", campaign, op(), params));
	}

	/** The message of the validation error that refuses the deed. */
	private static String refused(Engine engine, String campaign, Map<String, Object> params) {
		ToolResponse response = tools(engine).world("ACT", campaign, op(), params);
		Map<?, ?> error = (Map<?, ?>) Json.readMap(((TextContent) response.firstContent()).text()).get("error");
		assertEquals("VALIDATION_FAILED", error.get("code"), error.toString());
		return (String) error.get("message");
	}
}
