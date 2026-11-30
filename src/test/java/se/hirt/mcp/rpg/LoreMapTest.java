package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.ground.Route;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Terrain;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.world.TravelJourneyService;

/** Code design stage 4b, section 5: the world reaches the engine's map and roads. */
class LoreMapTest {
	private static final List<String> SEVERITY = List.of("light", "serious", "grave");

	@Test
	void aTownReachesItsRuinByPathAndItsFortByStreet() throws Exception {
		Found<Province> found = find("a hill town with a ruin and a fort", 1,
				w -> Arrays.stream(w.provinces)
						.filter(p -> !p.wild() && p.terrain == Terrain.HILLS && p.fort > 0
								&& Ground.places(w, p.id).stream().anyMatch(place -> place.kind() == PlaceKind.RUIN))
						.findFirst().orElse(null));
		Province p = found.it();
		Place ruin = Ground.places(found.world(), p.id).stream().filter(place -> place.kind() == PlaceKind.RUIN)
				.findFirst().orElseThrow();
		try (Engine engine = engine(tempDb("lore-walk"))) {
			String campaign = at(engine, found, p);
			String region = LoreDeedTest.ref(engine, campaign, "p" + p.id);
			new TravelJourneyService(engine.db(), engine.roller()).defineRisk(op(), campaign, region,
					map("frequency_seconds", 14400, "chance_percent", 0));
			// Two hours, and one for the hills, the one level of difficulty their routes take.
			assertEquals(180L,
					move(engine, campaign, LoreDeedTest.ref(engine, campaign, ruin.key())).get("travel_minutes"));
			assertEquals(180L + 30, move(engine, campaign, LoreDeedTest.ref(engine, campaign, "p" + p.id + "/fort"))
					.get("travel_minutes"));
		}
	}

	@Test
	void descriptionsUseWordsAndHillsAreRatedAsHills() throws Exception {
		Found<Province[]> found = find("a town next to a hill town", 1,
				w -> Arrays.stream(w.provinces).filter(p -> !p.wild())
						.flatMap(p -> Arrays.stream(p.neighbors).mapToObj(n -> w.provinces[n])
								.filter(n -> !n.wild() && n.terrain == Terrain.HILLS).map(n -> new Province[] {p, n}))
						.findFirst().orElse(null));
		Province hills = found.it()[1];
		try (Engine engine = engine(tempDb("lore-words"))) {
			String campaign = at(engine, found, found.it()[0]);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			List<String> written = engine.db().read(tx -> tx.query(
					"SELECT l.description FROM location l JOIN lore_place p ON p.location_id = l.id WHERE p.campaign_id = ?",
					cid).stream().map(r -> String.valueOf(r.str("description"))).toList());
			assertTrue(
					written.stream().anyMatch(
							d -> d.contains("), made ") && d.contains(" of the year ") && !d.contains(" ago")),
					written::toString);
			assertTrue(written.stream().noneMatch(d -> d.toLowerCase().matches(".*\\btier\\b.*")), written::toString);
			assertEquals(List.of("hills"),
					engine.db().read(tx -> tx.get("location", place(engine, cid, "p" + hills.id)).list("tags_json")));
			move(engine, campaign, LoreDeedTest.ref(engine, campaign, "p" + hills.id + "/town"));
			assertEquals("hills",
					engine.db().read(tx -> tx
							.query("SELECT policy_json FROM travel_journey WHERE campaign_id = ? ORDER BY id DESC", cid)
							.getFirst().map("policy_json").get("terrain")));
		}
	}

	@Test
	void anInterruptionInATroubledProvinceTellsTheTrouble() throws Exception {
		Found<Province> found = find("a troubled town with a place beside it", 1,
				w -> Arrays.stream(w.provinces)
						.filter(p -> !p.wild() && !Troubles.of(p).isEmpty() && Ground.places(w, p.id).size() > 1)
						.findFirst().orElse(null));
		World w = found.world();
		Province p = found.it();
		Trouble t = Troubles.of(p).getFirst();
		String began = ChronicleText.of(w, new Event.TroubleBegan(t.since(), p.id, t.kind(), t.severity()));
		try (Engine engine = engine(tempDb("lore-road"))) {
			String campaign = at(engine, found, p);
			String line = began.substring(0, began.length() - 1) + " in " + month(engine, campaign, t.since()) + " ("
					+ SEVERITY.get(Math.min(t.severity(), SEVERITY.size()) - 1) + ").";
			new TravelJourneyService(engine.db(), engine.roller()).defineRisk(op(), campaign, "DEFAULT",
					map("frequency_seconds", 14400, "chance_percent", 0, "authored_at_fraction", .5));
			Map<String, Object> trip = move(engine, campaign,
					LoreDeedTest.ref(engine, campaign, Ground.places(w, p.id).get(1).key()));
			List<?> hooks = (List<?>) ((Map<?, ?>) ((List<?>) trip.get("consequences")).getFirst()).get("hooks");
			assertTrue(hooks.stream().anyMatch(h -> h.toString().startsWith(line)), hooks::toString);
			assertTrue(hooks.size() <= 4, hooks::toString);
		}
	}

	@Test
	void setupPublishesTheWorldsMapOrLeavesADraft() throws Exception {
		World w = fresh(1, 0);
		try (Engine engine = engine(tempDb("lore-map"))) {
			String campaign = draft(engine, 1, null, null);
			Map<?, ?> made = (Map<?, ?>) ((Map<?, ?>) engine.campaigns().commitSetup(op(), campaign, null)
					.get("initial_narrative_state")).get("world_map");
			assertNull(made.get("status"));
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			for (Province p : w.provinces) {
				Long end = place(engine, cid, "p" + p.id + (p.wild() ? "" : "/town"));
				assertEquals(1L, engine.db().read(tx -> tx.count(
						"SELECT COUNT(*) FROM map_feature WHERE campaign_id = ? AND graph_ref = ? AND kind IN ('SETTLEMENT', 'REGION')",
						cid, Ref.of(Ref.LOCATION, end))).longValue(), p.name);
			}
			List<Route> routes = Ground.routes(w);
			assertEquals(routes.size(), engine.db().read(
					tx -> tx.count("SELECT COUNT(*) FROM map_feature WHERE campaign_id = ? AND kind = 'ROUTE'", cid))
					.intValue());
			for (Route r : routes) {
				long a = place(engine, cid, "p" + r.from() + (w.provinces[r.from()].wild() ? "" : "/town")),
						b = place(engine, cid, "p" + r.to() + (w.provinces[r.to()].wild() ? "" : "/town"));
				assertEquals(1L, engine.db().read(tx -> tx.count(
						"SELECT COUNT(*) FROM map_feature f JOIN location_connection c ON f.graph_ref = 'connection:' || c.id "
								+ "WHERE f.campaign_id = ? AND f.kind = 'ROUTE' AND c.location_a_id = ? AND c.location_b_id = ?",
						cid, Math.min(a, b), Math.max(a, b))).longValue());
			}
		}
		try (Engine engine = engine(tempDb("lore-map-refused"))) {
			String campaign = draft(engine, 1, null, Map.of("latitude", 89));
			Map<?, ?> made = (Map<?, ?>) ((Map<?, ?>) engine.campaigns().commitSetup(op(), campaign, null)
					.get("initial_narrative_state")).get("world_map");
			assertEquals("AUTHORING_REQUIRED", made.get("status"));
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			assertEquals(0L, engine.db()
					.read(tx -> tx.count("SELECT COUNT(*) FROM map_atlas WHERE campaign_id = ?", cid)).longValue());
			assertEquals(1L, engine.db().read(tx -> tx.count(
					"SELECT COUNT(*) FROM map_preparation WHERE campaign_id = ? AND status = 'DRAFT' AND payload_json LIKE '%road-p0-p1%'",
					cid)).longValue());
		}
	}

	/** A campaign opening in the province's town, in the month it was found in. */
	private static String at(Engine engine, Found<?> found, Province p) {
		String campaign = campaign(engine, found.seed(), p.name);
		advanceMonths(engine, campaign, found.months());
		return campaign;
	}

	private static Map<String, Object> move(Engine engine, String campaign, String to) {
		return engine.world().move(op(), campaign, to, null, false, null, null);
	}
}
