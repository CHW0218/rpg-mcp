package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lore.bridge.Worlds;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.Simulation;
import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.Calendar;
import se.hirt.mcp.rpg.protocol.RpgException;

/** Code design stage 2, section 8: the world behind a campaign, through the engine. */
class LoreBridgeTest {
	static final int SEEDS = 40, HISTORY_MONTHS = 2400, DAYS_PER_MONTH = 30, DAYS_PER_YEAR = 360,
			MINUTES_PER_DAY = 1440;

	@Test
	void committedCampaignHasTheWorldsGeographyAndOpensInItsTown() throws Exception {
		try (Engine engine = engine(tempDb("lore-geography"))) {
			String campaign = campaign(engine, 1, null);
			World w = fresh(1, 0);
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			Map<String, Long> kinds = engine.db().read(tx -> Map.of("regions",
					tx.count("SELECT COUNT(*) FROM location WHERE campaign_id = ? AND kind = 'REGION'", cid), "towns",
					tx.count("SELECT COUNT(*) FROM location WHERE campaign_id = ? AND kind = 'SETTLEMENT'", cid),
					"roads",
					tx.count("SELECT COUNT(*) FROM location_connection WHERE campaign_id = ? AND kind = 'ROAD'", cid)));
			long towns = Arrays.stream(w.provinces).filter(p -> !p.wild()).count();
			// One region per province, and the one the published region map is drawn for.
			assertEquals(Map.of("regions", 48L + 1, "towns", towns, "roads", (long) Ground.routes(w).size()), kinds);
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
			World w = fresh(1, 60);
			Row row = engine.db().read(tx -> tx.queryOne("SELECT * FROM lore_world WHERE campaign_id = ?", cid))
					.orElseThrow();
			assertEquals(60, row.integer("months"));
			assertEquals(w.log.hash(), row.str("log_hash"));

			List<String> expected = new ArrayList<>();
			for (Event e : w.log.events()) {
				if (e.month() >= HISTORY_MONTHS && !e.minor() && e.circle() != Event.Circle.CLOSED) {
					expected.add(line(engine, campaign, w, e));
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
			Found<Province> found = find("a town that changes owner", 120,
					w -> Arrays.stream(w.provinces)
							.filter(p -> !p.wild() && p.ownerSince == w.month && w.month > HISTORY_MONTHS).findFirst()
							.orElse(null));
			String before = ownerName(fresh(found.seed(), found.months() - 1), found.it()),
					after = ownerName(found.world(), found.it());
			assertNotEquals(before, after);
			String campaign = campaign(engine, found.seed(), found.it().name);
			advanceMonths(engine, campaign, found.months() - 1);
			assertTrue(owner(view(engine, campaign, "here")).startsWith(before));
			advanceMonths(engine, campaign, 1);
			assertTrue(owner(view(engine, campaign, "here")).startsWith(after));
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
			assertEquals(12 + " " + fresh(1, 12).log.hash(), before.str("w"));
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

			// A camp in the first province of the deep wild: placed in its region; no one owns it; its bands and sites.
			World w = fresh(1, 0);
			int camp = Arrays.stream(w.provinces).filter(Province::wild).findFirst().orElseThrow().id;
			String wild = draft(engine, 1, "Camp", w.provinces[camp].name);
			engine.campaigns().commitSetup(op(), wild, null);
			long cid = Ref.id(wild, Ref.CAMPAIGN);
			assertEquals(place(engine, cid, "p" + camp),
					engine.db().read(tx -> tx.get("location", tx.get("campaign", cid).lng("current_location_id")))
							.lng("parent_id"));
			Map<String, Object> here = view(engine, wild, "here");
			assertEquals(List.of("no one", true, w.armiesAt(camp).size(), w.provinces[camp].sites.size()),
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

	static List<?> warnings(Engine engine, String campaign) {
		ToolResponse response = tools(engine).world("VIEW", campaign, null, Map.of("of", "map"));
		Map<?, ?> meta = (Map<?, ?>) Json.readMap(((TextContent) response.firstContent()).text()).get("meta");
		return (List<?>) meta.get("warnings");
	}

	/**
	 * A committed campaign on the seed's world, opening in the named town or the first candidate.
	 */
	static String campaign(Engine engine, long seed, String town) {
		String campaign = draft(engine, seed, town, null);
		engine.campaigns().commitSetup(op(), campaign, null);
		engine.sessions().bootstrap(op(), campaign, null);
		return campaign;
	}

	/**
	 * A campaign ready to commit on the seed's world; the opening is the first candidate when null.
	 */
	static String draft(Engine engine, long seed, String town, Object region) {
		String campaign = (String) engine.campaigns().create(op(), null, null).get("campaign");
		Map<String, Object> summary = generate(engine, campaign, seed);
		String opening = town != null ? town
				: (String) ((Map<?, ?>) ((List<?>) summary.get("starting_towns")).get(0)).get("town");
		engine.campaigns().updateSetup(op(), campaign, null, map("content_profile", "PEGI_16", "experience",
				"SURPRISE_ME", "rules", Map.of(), "continuation", "CHECKPOINT"));
		String pc = (String) engine.characters().createDraft(op(), campaign,
				map("name", "Solo", "species", "Dwarf", "class", "Fighter", "ability_scores",
						map("STR", 15, "CON", 14, "DEX", 13, "WIS", 12, "INT", 10, "CHA", 8), "background", "Criminal",
						"background_ability_scores", map("DEX", 2, "CON", 1), "skills",
						List.of("Athletics", "Perception"), "personality", "Grim.", "fighting_style",
						"Great Weapon Fighting", "weapon_mastery", List.of("Longsword", "Greataxe", "Handaxe")),
				true).get("character");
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

	static Map<String, Object> view(Engine engine, String campaign, String of) {
		Map<String, Object> view = ok(tools(engine).world("VIEW", campaign, null, Map.of("of", of)));
		view.remove("meta");
		return view;
	}

	/**
	 * The figure a view says in words (CODE-DESIGN-POLISH 3): "132 gp", "2 of 5", "a day's road",
	 * "here".
	 */
	static int n(Object said) {
		String s = String.valueOf(said);
		return s.equals("here") ? 0 : s.startsWith("a ") ? 1 : Integer.parseInt(s.split(" ")[0].replace(",", ""));
	}

	/** Road days as a view says them. */
	static String road(int days) {
		return days == 0 ? "here" : days == 1 ? "a day's road" : days + " days' road";
	}

	static WorldTools tools(Engine engine) {
		WorldTools tools = new WorldTools();
		tools.engine = engine;
		return tools;
	}

	@SuppressWarnings("unchecked")
	static Map<String, Object> ok(ToolResponse response) {
		assertFalse(response.isError(), () -> ((TextContent) response.firstContent()).text());
		return (Map<String, Object>) Json.readMap(((TextContent) response.firstContent()).text()).get("result");
	}

	private static String owner(Map<String, Object> view) {
		return view.get("owner").toString();
	}

	private static String ownerName(World w, Province p) {
		return w.provinces[p.id].owner == World.NONE ? "no one" : w.realm(w.provinces[p.id].owner).name;
	}

	static void advanceMonths(Engine engine, String campaign, int months) {
		for (int m = 0; m < months; m++) {
			engine.sessions().advanceTime(op(), campaign, DAYS_PER_MONTH * MINUTES_PER_DAY, "a month");
		}
	}

	static void advanceYears(Engine engine, String campaign, int years) {
		for (int y = 0; y < years; y++) {
			engine.sessions().advanceTime(op(), campaign, DAYS_PER_YEAR * MINUTES_PER_DAY, "a year");
		}
	}

	/**
	 * A month as the player reads it (code design stage 7, one date): before Day 1 "Y… M…", from it
	 * the engine's date at the month's middle (day 15 of its 30) as "early", "mid" or "late" (days
	 * 1-10, 11-20, 21 on) of its month.
	 */
	static String month(Engine engine, String campaign, int month) {
		return day(engine, campaign, month, DAYS_PER_MONTH / 2);
	}

	/**
	 * A deed's date: the day of its world month (0 to 29), named as {@link #month} names a month.
	 */
	static String day(Engine engine, String campaign, int month, int of) {
		if (month < HISTORY_MONTHS - 1) {
			return Worlds.month(Worlds.world(engine.db(), Ref.id(campaign, Ref.CAMPAIGN)), month);
		}
		Map<String, Object> d = engine.db().read(tx -> Calendar.forCampaign(tx, Ref.id(campaign, Ref.CAMPAIGN)))
				.dateOf(((month - HISTORY_MONTHS + 1) * (long) DAYS_PER_MONTH + of) * MINUTES_PER_DAY);
		int day = (int) d.get("day");
		return (day <= 10 ? "early " : day <= 20 ? "mid " : "late ") + d.get("month_name") + ", year " + d.get("year");
	}

	/** An event's line with its month so named. */
	static String line(Engine engine, String campaign, World w, Event e) {
		return month(engine, campaign, e.month()) + ": " + ChronicleText.of(w, e);
	}

	/** The seed's world after its history and the given months of play; Day 1 is after none. */
	static World fresh(long seed, int months) {
		World w = WorldGen.generate(seed, World.NONE);
		Schedule schedule = Simulation.schedule();
		for (int m = 0; m < HISTORY_MONTHS + months; m++) {
			schedule.month(w);
		}
		return w;
	}

	/** The seed, the months of play that give the world, and what a test's need found in it. */
	record Found<T>(long seed, int months, World world, T it) {
	}

	/**
	 * The first of seeds 1 to 40, and of their months of play 1 to {@code months}, where
	 * {@code need} finds something; so a test finds its situation instead of pinning one world's.
	 */
	static <T> Found<T> find(String what, int months, java.util.function.Function<World, T> need) {
		for (long seed = 1; seed <= SEEDS; seed++) {
			World w = WorldGen.generate(seed, World.NONE);
			Schedule schedule = Simulation.schedule();
			for (int m = 1 - HISTORY_MONTHS; m <= months; m++) {
				schedule.month(w);
				T it = m < 1 ? null : need.apply(w);
				if (it != null) {
					return new Found<>(seed, m, w, it);
				}
			}
		}
		return fail("No seed of 1 to " + SEEDS + " has " + what + " in " + months + " months of play.");
	}

	/**
	 * Whether the event's news had reached the province by the start of the world's month (code
	 * design stage 8, section 3): its day, then the road from the nearest province it names.
	 */
	static boolean arrived(World w, int event, int at) {
		Event e = w.log.events().get(event);
		int[][] days = Ground.days(w);
		int road = e.namedProvinces().stream().mapToInt(p -> days[p][at]).min().orElse(0);
		return (e.month() - w.month) * DAYS_PER_MONTH + event % DAYS_PER_MONTH + road <= 0;
	}

	static int province(World w, String name) {
		return Arrays.stream(w.provinces).filter(p -> p.name.equals(name)).findFirst().orElseThrow().id;
	}

	static String town(Engine engine, String campaign) {
		return engine.db()
				.read(tx -> tx
						.get("location", tx.get("campaign", Ref.id(campaign, Ref.CAMPAIGN)).lng("current_location_id"))
						.str("name"));
	}

	static Long place(Engine engine, long cid, String key) {
		return engine.db().read(tx -> tx
				.queryOne("SELECT location_id FROM lore_place WHERE campaign_id = ? AND place_key = ?", cid, key)
				.map(r -> r.lng("location_id")).orElse(null));
	}
}
