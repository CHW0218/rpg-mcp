package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.List;
import java.util.Map;
import lore.bridge.Worlds;
import lore.strategic.model.Event;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.Calendar;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * The fourth play-test's year (seed 7, Garewick): the world's month is the clock's after every
 * advance and journey, and each event of the months run is logged in its month under its own date.
 */
class LoreYearTest {
	private static final int MONTH = DAYS_PER_MONTH * MINUTES_PER_DAY, JOURNEY_SECONDS = 864_000, LEGS = 20;
	/** The session's advances in minutes and its journeys by town, in order (calls log, 4-long). */
	private static final List<Object> PLAYED = List.of(300, 540, 540, 240, 600, 360, 480, 10080, 10080, 20160,
			"Piormund", 600, 1980, 10080, 4320, 10080, 10080, 4320, 900, 720, 840, "Baermund", 180, 31680, 48960,
			"Piormund", "Jaburg", 720, 250, 5760, "Wamere", "Jaburg", "Piormund", "Baermund", 6480, 31680, 30480, "pay",
			11520, 25920, 30240, 44640, 44640, 28800, 58080, 1440);

	@Test
	void aYearPlayedKeepsTheWorldOnTheClockAndDatesEachEventByItsOwnDay() throws Exception {
		try (Engine engine = engine(tempDb("lore-year"))) {
			String campaign = campaign(engine, 7, "Baermund");
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			LivingWorldTools travel = new LivingWorldTools();
			travel.engine = engine;
			ok(travel.worldTravel("DEFINE_TRAVEL_RISK", campaign, op(), Map.of("scope", "DEFAULT", "policy",
					Map.of("frequency_seconds", 14400, "chance_percent", 0, "authored_at_fraction", .5))));
			String realm = null;
			for (Object step : PLAYED) {
				if (step instanceof Integer minutes) {
					LoreSecondNowTest.rest(engine, campaign, minutes);
				} else if (step.equals("pay")) {
					World w = Worlds.world(engine.db(), cid);
					realm = w.realm(w.provinces[province(w, "Baermund")].owner).name;
					act(engine, campaign, Map.of("deed", "give", "to", "reeve", "coin", "10 gp"));
				} else {
					String town = (String) step;
					Map<String, Object> leg = ok(travel.worldTravel("MOVE_PARTY", campaign, op(),
							Map.of("to", ref(engine, campaign, "p" + province(fresh(7, 0), town) + "/town"))));
					// The midway meeting of every road is let pass, as the session did.
					for (int legs = 0; legs < LEGS && Boolean.TRUE.equals(leg.get("active")); legs++) {
						if ("INTERRUPTED".equals(leg.get("status"))) {
							ok(travel.worldTravel("RESOLVE_OPPORTUNITY", campaign, op(),
									Map.of("resolution", "AVOIDED")));
						}
						leg = ok(travel.worldTravel("CONTINUE_JOURNEY", campaign, op(),
								Map.of("seconds", JOURNEY_SECONDS)));
					}
					assertEquals(town, town(engine, campaign));
				}
				long clock = engine.db().read(tx -> GameTime.currentSeq(tx, cid));
				assertEquals(HISTORY_MONTHS - 1 + clock / MONTH, Worlds.world(engine.db(), cid).month,
						"at minute " + clock);
			}

			World w = Worlds.world(engine.db(), cid);
			Calendar calendar = engine.db().read(tx -> Calendar.forCampaign(tx, cid));
			List<Row> logged = engine.db()
					.read(tx -> tx.query("SELECT game_seq, title FROM world_event WHERE campaign_id = ?", cid));
			// The band's deeds are the engine's own events, dated by their own day (code design kernel, A0).
			List<String> deeds = engine.db().read(
					tx -> tx.query("SELECT summary FROM event WHERE campaign_id = ? AND type = 'WORLD_DEED'", cid))
					.stream().map(r -> r.str("summary")).toList();
			int played = 0;
			for (Event e : w.log.events()) {
				if (e.minor() || e.month() < HISTORY_MONTHS - 1 || e instanceof Event.Deed
						|| e.circle() == Event.Circle.CLOSED) {
					continue;
				}
				String text = ": " + ChronicleText.of(w, e);
				Row row = logged.stream().filter(r -> r.str("title").endsWith(text)).findFirst().orElseThrow();
				long seq = row.lng("game_seq"), start = (e.month() - HISTORY_MONTHS + 1L) * MONTH;
				assertTrue(seq >= start && seq < start + MONTH, row.str("title"));
				// A deed is dated by its own day; the month's other events by its middle.
				String date = e instanceof Event.Deed ? said(calendar.dateOf(seq - seq % MINUTES_PER_DAY))
						: month(engine, campaign, e.month());
				assertEquals(date + text, row.str("title"));
				played++;
			}
			String paid = " gave 10 gp to ";
			String deed = deeds.stream().filter(d -> d.contains(paid)).findFirst().orElseThrow();
			// The session's case: done in June, in a world month that began on 30 May; dated by its own day.
			assertTrue(deed.startsWith("mid June, year 201: A band led by Solo" + paid), deed);
			assertTrue(played > 1, "events of the year: " + played);
		}
	}

	private static String said(Map<String, Object> date) {
		int day = (int) date.get("day");
		return (day <= 10 ? "early " : day <= 20 ? "mid " : "late ") + date.get("month_name") + ", year "
				+ date.get("year");
	}
}
