package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.Simulation;
import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.report.Chronicle;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;

/** Code design stage 2, section 8: the world behind a campaign, through the engine. */
class LoreBridgeTest {
	private static final int HISTORY_MONTHS = 2400, DAYS_PER_YEAR = 360, MINUTES_PER_DAY = 1440;

	@Test
	void committedCampaignHasTheWorldsGeographyAndOpensInItsTown() throws Exception {
		try (Engine engine = engine(tempDb("lore-geography"))) {
			String campaign = campaign(engine, 1, null);
			World w = fresh(1, 1);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			Map<String, Long> kinds = engine.db().read(tx -> Map.of("regions",
					tx.count("SELECT COUNT(*) FROM location WHERE campaign_id = ? AND kind = 'REGION'", cid), "towns",
					tx.count("SELECT COUNT(*) FROM location WHERE campaign_id = ? AND kind = 'SETTLEMENT'", cid),
					"roads",
					tx.count("SELECT COUNT(*) FROM location_connection WHERE campaign_id = ? AND kind = 'ROAD'", cid)));
			long towns = java.util.Arrays.stream(w.provinces).filter(p -> !p.wild()).count();
			assertEquals(Map.of("regions", 48L, "towns", towns, "roads", (long) Ground.routes(w).size()), kinds);
			Row opening = engine.db()
					.read(tx -> tx.get("location", tx.get("campaign", cid).lng("current_location_id")));
			assertEquals(town(engine, campaign), opening.str("name"));
			int p = province(w, opening.str("name"));
			assertEquals(opening.id(), place(engine, cid, "p" + p + "/town"));
			assertEquals(place(engine, cid, "p" + p), opening.lng("parent_id"));
			assertEquals("Lands of " + opening.str("name"),
					engine.db().read(tx -> tx.get("location", opening.lng("parent_id"))).str("name"));
		}
	}

	@Test
	void fiveYearsRunSixtyMonthsAndWriteTheirEventsAndPlaces() throws Exception {
		try (Engine engine = engine(tempDb("lore-advance"))) {
			String campaign = campaign(engine, 1, null);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			advanceYears(engine, campaign, 5);
			World w = fresh(1, 61);
			Row row = engine.db().read(tx -> tx.queryOne("SELECT * FROM lore_world WHERE campaign_id = ?", cid))
					.orElseThrow();
			assertEquals(61, row.integer("months"));
			assertEquals(w.log.hash(), row.str("log_hash"));

			List<String> expected = new ArrayList<>();
			for (Event e : w.log.events()) {
				if (e.month() >= HISTORY_MONTHS && !e.minor()) {
					expected.add(Chronicle.line(w, e));
				}
			}
			List<Row> events = engine.db().read(tx -> tx.query(
					"SELECT * FROM world_event WHERE campaign_id = ? AND provenance = 'MECHANICAL_CONSEQUENCE' ORDER BY id",
					cid));
			assertEquals(expected, events.stream().map(r -> r.str("title")).toList());
			for (Row e : events) {
				assertEquals(List.of("RUMOR"), e.list("channels_json"));
				for (Object region : e.list("affected_refs_json")) {
					String name = engine.db().read(tx -> tx.get("location", Ref.id(region.toString(), Ref.LOCATION)))
							.str("name");
					assertTrue(e.str("title").contains(name.replace("Lands of ", "")),
							e.str("title") + " names " + name);
				}
			}
			for (Province p : w.provinces) {
				for (Place place : Ground.places(w, p.id)) {
					assertNotNull(place(engine, cid, place.key()), place.key());
				}
			}
		}
	}

	@Test
	void hereNamesTheOwnerBeforeAndAfterTheProvinceChangesHands() throws Exception {
		try (Engine engine = engine(tempDb("lore-owner"))) {
			// On seed 3, Ilel passes from realm 3 to realm 56 in the campaign's first year.
			String campaign = campaign(engine, 3, "Ilel");
			assertTrue(owner(view(engine, campaign, "here")).startsWith(owner(fresh(3, 1), 3)));
			advanceYears(engine, campaign, 1);
			assertTrue(owner(view(engine, campaign, "here")).startsWith(owner(fresh(3, 13), 56)));
		}
	}

	@Test
	void restoringACheckpointRewindsTheWorld() throws Exception {
		try (Engine engine = engine(tempDb("lore-rewind"))) {
			String campaign = campaign(engine, 1, null);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			advanceYears(engine, campaign, 1);
			String checkpoint = (String) engine.checkpoints().create(op(), campaign, "before").get("checkpoint");
			String sql = "SELECT (SELECT months || ' ' || log_hash FROM lore_world WHERE campaign_id = ?) AS w, "
					+ "(SELECT COUNT(*) FROM world_event WHERE campaign_id = ?) AS n";
			Row before = engine.db().read(tx -> tx.queryOne(sql, cid, cid)).orElseThrow();
			Map<String, Object> map = view(engine, campaign, "map");
			advanceYears(engine, campaign, 3);
			assertNotEquals(before.asMap(), engine.db().read(tx -> tx.queryOne(sql, cid, cid)).orElseThrow().asMap());
			engine.checkpoints().restore(op(), campaign, checkpoint, "back");
			assertEquals(before.asMap(), engine.db().read(tx -> tx.queryOne(sql, cid, cid)).orElseThrow().asMap());
			assertEquals(13 + " " + fresh(1, 13).log.hash(), before.str("w"));
			assertEquals(map, view(engine, campaign, "map"));
		}
	}

	@Test
	void theContextPacketCarriesTheWorldAndGenerateIsRepeatable() throws Exception {
		try (Engine engine = engine(tempDb("lore-context"))) {
			String campaign = campaign(engine, 1, null);
			Map<?, ?> world = (Map<?, ?>) engine.sessions().bootstrap(op(), campaign, null).get("world");
			assertEquals(town(engine, campaign), world.get("province"));
			assertEquals(List.of("province", "owner", "ruler", "step", "war", "prosperity", "devastation", "unrest",
					"bands", "events"), List.copyOf(world.keySet().stream().map(Object::toString).toList()));

			String other = (String) engine.campaigns().create(op(), null, null).get("campaign");
			Map<String, Object> first = generate(engine, other, 7);
			assertEquals(first, generate(engine, other, 7));
			assertEquals(6, ((List<?>) first.get("starting_towns")).size());
		}
	}

	@Test
	void onceGeneratedTheOpeningMustLieInTheWorld() throws Exception {
		try (Engine engine = engine(tempDb("lore-opening"))) {
			String campaign = draft(engine, 1, "Camp", null);
			RpgException refused = assertThrows(RpgException.class,
					() -> engine.campaigns().commitSetup(op(), campaign, null));
			assertTrue(String.valueOf(refused.details()).contains("world:GENERATE"), refused.toString());

			// A camp in the deep wild of Zaggul: placed in its region; no one owns it; its bands and sites.
			String wild = draft(engine, 1, "Camp", "Zaggul");
			engine.campaigns().commitSetup(op(), wild, null);
			long cid = Ref.id(wild, Ref.CAMPAIGN);
			World w = fresh(1, 1);
			int zaggul = province(w, "Zaggul");
			assertEquals(place(engine, cid, "p" + zaggul),
					engine.db().read(tx -> tx.get("location", tx.get("campaign", cid).lng("current_location_id")))
							.lng("parent_id"));
			Map<String, Object> here = view(engine, wild, "here");
			assertEquals(List.of("no one", true, w.armiesAt(zaggul).size(), w.provinces[zaggul].sites.size()),
					List.of(here.get("owner"), here.get("deep_wild"), ((List<?>) here.get("bands")).size(),
							((List<?>) here.get("places")).size()));
			Map<?, ?> world = (Map<?, ?>) engine.sessions().bootstrap(op(), wild, null).get("world");
			assertEquals("no one", world.get("owner"));
		}
	}

	@Test
	void ruleDriftStaysReported() throws Exception {
		try (Engine engine = engine(tempDb("lore-drift"))) {
			String campaign = campaign(engine, 1, null);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			engine.db().mutate(se.hirt.mcp.rpg.persistence.Database.Mutation.of("drift_fixture", cid, op(), "GM", null),
					tx -> {
						tx.update("lore_world",
								tx.queryOne("SELECT id FROM lore_world WHERE campaign_id = ?", cid).orElseThrow().id(),
								map("log_hash", "rules-of-old"));
						return Map.of();
					});
			assertEquals(1, warnings(engine, campaign).size());
			advanceYears(engine, campaign, 1);
			assertEquals(1,
					engine.db().read(tx -> tx.queryOne("SELECT drifted FROM lore_world WHERE campaign_id = ?", cid))
							.orElseThrow().integer("drifted"));
			assertEquals(1, warnings(engine, campaign).size());
		}
	}

	private static List<?> warnings(Engine engine, String campaign) {
		ToolResponse response = tools(engine).world("VIEW", campaign, null, Map.of("of", "map"));
		Map<?, ?> meta = (Map<?, ?>) Json.readMap(((TextContent) response.firstContent()).text()).get("meta");
		return (List<?>) meta.get("warnings");
	}

	/**
	 * A committed campaign on the seed's world, opening in the named town or the first candidate.
	 */
	private static String campaign(Engine engine, long seed, String town) {
		String campaign = draft(engine, seed, town, null);
		engine.campaigns().commitSetup(op(), campaign, null);
		engine.sessions().bootstrap(op(), campaign, null);
		return campaign;
	}

	/**
	 * A campaign ready to commit on the seed's world; the opening is the first candidate when null.
	 */
	private static String draft(Engine engine, long seed, String town, String region) {
		String campaign = (String) engine.campaigns().create(op(), null, null).get("campaign");
		Map<String, Object> summary = generate(engine, campaign, seed);
		String opening = town != null ? town
				: (String) ((Map<?, ?>) ((List<?>) summary.get("starting_towns")).get(0)).get("town");
		engine.campaigns().updateSetup(op(), campaign, null, map("content_profile", "PEGI_16", "experience",
				"SURPRISE_ME", "rules", Map.of(), "continuation", "CHECKPOINT"));
		String pc = (String) engine.characters()
				.createDraft(op(), campaign,
						map("name", "Solo", "species", "Dwarf", "class", "Fighter", "ability_scores",
								map("STR", 15, "CON", 14, "DEX", 13, "WIS", 12, "INT", 10, "CHA", 8), "background",
								"Criminal", "background_ability_scores", map("DEX", 2, "CON", 1), "skills",
								List.of("Athletics", "Perception"), "personality", "Grim."),
						true)
				.get("character");
		engine.characters().commitDraft(op(), campaign, pc, null);
		engine.campaigns().updateSetup(op(), campaign, null, map("party", "SURPRISE_ME", "adventure",
				map("premise", "x", "opening_location", opening, "immediate_goal", "survive", "region", region)));
		return campaign;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> generate(Engine engine, String campaign, long seed) {
		return (Map<String, Object>) ok(tools(engine).world("GENERATE", campaign, op(), Map.of("seed", seed)))
				.get("summary");
	}

	private static Map<String, Object> view(Engine engine, String campaign, String of) {
		Map<String, Object> view = ok(tools(engine).world("VIEW", campaign, null, Map.of("of", of)));
		view.remove("meta");
		return view;
	}

	private static WorldTools tools(Engine engine) {
		WorldTools tools = new WorldTools();
		tools.engine = engine;
		return tools;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> ok(ToolResponse response) {
		assertFalse(response.isError(), () -> ((TextContent) response.firstContent()).text());
		return (Map<String, Object>) Json.readMap(((TextContent) response.firstContent()).text()).get("result");
	}

	private static String owner(Map<String, Object> view) {
		return view.get("owner").toString();
	}

	/** The name of Ilel's owner, checked to be the expected realm. */
	private static String owner(World w, int realm) {
		assertEquals(realm, w.provinces[province(w, "Ilel")].owner);
		return w.realm(realm).name;
	}

	private static void advanceYears(Engine engine, String campaign, int years) {
		for (int y = 0; y < years; y++) {
			engine.sessions().advanceTime(op(), campaign, DAYS_PER_YEAR * MINUTES_PER_DAY, "a year");
		}
	}

	/** The seed's world after its history and the given months of play. */
	private static World fresh(long seed, int months) {
		World w = WorldGen.generate(seed, World.NONE);
		Schedule schedule = Simulation.schedule();
		for (int m = 0; m < HISTORY_MONTHS + months; m++) {
			schedule.month(w);
		}
		return w;
	}

	private static int province(World w, String name) {
		return java.util.Arrays.stream(w.provinces).filter(p -> p.name.equals(name)).findFirst().orElseThrow().id;
	}

	private static String town(Engine engine, String campaign) {
		return engine.db()
				.read(tx -> tx
						.get("location", tx.get("campaign", Ref.id(campaign, Ref.CAMPAIGN)).lng("current_location_id"))
						.str("name"));
	}

	private static Long place(Engine engine, long cid, String key) {
		return engine.db().read(tx -> tx
				.queryOne("SELECT location_id FROM lore_place WHERE campaign_id = ? AND place_key = ?", cid, key)
				.map(r -> r.lng("location_id")).orElse(null));
	}
}
