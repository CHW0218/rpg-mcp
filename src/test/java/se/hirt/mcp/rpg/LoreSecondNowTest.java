package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.ToolResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lore.ground.Ground;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;

/** Code design stage 7, tests 2 and 3 for part A: the state on every result and the age of news. */
class LoreSecondNowTest {
	private static final int MINUTES_PER_DAY = 1440, MONTH = 30 * MINUTES_PER_DAY, TWO_YEARS = 24;

	@Test
	void whatChangedComesFromTheRowsTheRoadIsTheRoadAndMetLocalsAreHere() throws Exception {
		var found = find("a month with an event at a town that has a neighbour", 60, LoreSecondNowTest::heard);
		Province t = found.world().provinces[found.it()[0]];
		String text = ": " + ChronicleText.of(found.world(), found.world().log.events().get(found.it()[1]));
		try (Engine engine = engine(tempDb("lore-second-changed"))) {
			String campaign = LoreBridgeTest.campaign(engine, found.seed(), t.name);
			advanceMonths(engine, campaign, found.months() - 1);
			Map<?, ?> now = LoreAnswerTest.now(rest(engine, campaign, MONTH));
			String line = lines(now.get("changed")).getFirst(), month = line.substring(line.indexOf(' ') + 1);
			// One date: the month just run is named in the engine's calendar month that now.date is in.
			assertTrue(
					line.endsWith(text) && ((String) now.get("date")).endsWith(month.substring(0, month.indexOf(':'))),
					now.toString());
			// Read again: built from the journal and the world, not from a mark of what was shown.
			assertEquals(line,
					lines(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("changed"))
							.getFirst());
			assertFalse(lines(LoreAnswerTest.now(rest(engine, campaign, 10)).get("changed")).contains(line));

			String innkeeper = (String) act(engine, campaign, Map.of("deed", "meet", "role", "innkeeper"))
					.get("character");
			String name = engine.db().read(tx -> tx.get("character", Ref.id(innkeeper, Ref.CHARACTER))).str("name");
			assertTrue(lines(LoreAnswerTest.now(rest(engine, campaign, 10)).get("here"))
					.contains(name + ", innkeeper of " + t.name));

			Province next = found.world().provinces[found.it()[2]];
			LivingWorldTools travel = new LivingWorldTools();
			travel.engine = engine;
			ok(travel.worldTravel("DEFINE_TRAVEL_RISK", campaign, op(), Map.of("scope", "DEFAULT", "policy",
					Map.of("frequency_seconds", 14400, "chance_percent", 0, "authored_at_fraction", .5))));
			String at = (String) LoreAnswerTest.now(travel.worldTravel("MOVE_PARTY", campaign, op(),
					Map.of("to", ref(engine, campaign, "p" + next.id + "/town")))).get("at");
			int days = Ground.days(found.world())[t.id][next.id];
			assertTrue(at.startsWith("on the road from " + t.name + " to " + next.name + ", day ")
					&& at.endsWith(" of " + days), at);
		}
	}

	@Test
	void newsTellsTheDaysSinceItArrivedHere() throws Exception {
		var found = find("news ten road days away", 60, LoreSecondNowTest::tenDays);
		World w = found.world();
		int town = found.it()[0], event = found.it()[1];
		try (Engine engine = engine(tempDb("lore-second-news"))) {
			String campaign = LoreBridgeTest.campaign(engine, found.seed(), w.provinces[town].name);
			advanceMonths(engine, campaign, found.months());
			// Arrived on the event's day plus ten road days; read three days after that.
			rest(engine, campaign, (event % 30 + 10 + 3) * MINUTES_PER_DAY);
			String text = ": " + ChronicleText.of(w, w.log.events().get(event));
			assertTrue(((List<?>) view(engine, campaign, Map.of("of", "here")).get("news")).stream()
					.map(n -> (Map<?, ?>) n)
					.anyMatch(n -> ((String) n.get("text")).endsWith(text) && "3 days ago".equals(n.get("heard"))));
		}
	}

	/**
	 * After two years of play, a town with a neighbouring town where the only news to arrive in the
	 * month that runs this month is a trouble begun there on its first day, so that it is the first
	 * line of what changed: {town, event, neighbour}.
	 */
	private static int[] heard(World w) {
		if (w.month < HISTORY_MONTHS - 1 + TWO_YEARS) {
			return null;
		}
		for (int e = w.log.size() - 1; w.log.events().get(e).month() == w.month; e--) {
			Province t = w.log.events().get(e) instanceof Event.TroubleBegan b && e % DAYS_PER_MONTH == 0
					? w.provinces[b.province()] : null;
			int next = t == null ? -1
					: Arrays.stream(t.neighbors).filter(n -> !w.provinces[n].wild()).findFirst().orElse(-1);
			if (next < 0 || t.wild() || t.owner == World.NONE) {
				continue;
			}
			int[][] days = Ground.days(w);
			if (IntStream.range(0, w.log.size()).filter(x -> lastMonth(w, days, x, t.id)).count() == 1) {
				return new int[] {t.id, e, next};
			}
		}
		return null;
	}

	/**
	 * Whether the event's news reaches the town in the month of play that ends as this month is
	 * run.
	 */
	private static boolean lastMonth(World w, int[][] days, int event, int at) {
		int day = reaches(w, days, event, at);
		return -DAYS_PER_MONTH < day && day <= 0;
	}

	/** The open events whose news reached the town in the last two years. */
	static long recent(World w, int town) {
		int[][] days = Ground.days(w);
		return IntStream.range(0, w.log.size()).filter(e -> w.log.events().get(e).circle() != Event.Circle.CLOSED)
				.map(e -> reaches(w, days, e, town)).filter(d -> d >= -TWO_YEARS * DAYS_PER_MONTH && d <= 0).count();
	}

	/**
	 * The day, from the start of the world's month, on which the event's news reaches the town
	 * (code design stage 8, section 3): its day, then the road from the nearest province it names,
	 * else from its first realm's capital; never if the road is longer than its reach. Closed
	 * courts are left out.
	 */
	private static int reaches(World w, int[][] days, int event, int at) {
		Event e = w.log.events().get(event);
		Realm r = e.namedRealms().isEmpty() ? null : w.realm(e.namedRealms().getFirst());
		int capital = r == null || r.capital == World.NONE ? at : r.capital;
		int road = e.namedProvinces().stream().mapToInt(p -> days[p][at]).min().orElse(days[capital][at]);
		return road > e.reach() ? Integer.MAX_VALUE
				: (e.month() - w.month) * DAYS_PER_MONTH + event % DAYS_PER_MONTH + road;
	}

	/**
	 * A town and a major event of this month, ten road days from the nearest province it names,
	 * naming neither the town nor its owner, arriving before the month's end: {town, event}.
	 */
	private static int[] tenDays(World w) {
		int[][] days = Ground.days(w);
		for (int e = w.log.size() - 1; w.log.events().get(e).month() == w.month; e--) {
			Event event = w.log.events().get(e);
			for (Province t : w.provinces) {
				int from = event.namedProvinces().stream().mapToInt(p -> days[p][t.id]).min().orElse(-1);
				if (from == 10 && !t.wild() && !event.minor() && !event.namedRealms().contains(t.owner)
						&& e % 30 + 13 < 30) {
					return new int[] {t.id, e};
				}
			}
		}
		return null;
	}

	static ToolResponse rest(Engine engine, String campaign, int minutes) {
		RpgTools rpg = new RpgTools();
		rpg.engine = engine;
		return rpg.restTime("ADVANCE", campaign, op(), Map.of("minutes", minutes));
	}
}
