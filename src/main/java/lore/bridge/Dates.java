package lore.bridge;

import java.util.Map;
import java.util.WeakHashMap;
import lore.strategic.model.Event;
import lore.strategic.model.World;
import lore.strategic.report.Chronicle;
import lore.strategic.report.ChronicleText;
import se.hirt.mcp.rpg.session.Calendar;

/**
 * One date (code design stage 7, A1.7 as reviewed): a month of play is named by the engine's
 * calendar at the minute it begins, "early December, year 202"; history before Day 1 keeps "Y… M…".
 * The engine's months have their own lengths and cannot be given 30 days, so the world's months are
 * placed on that calendar instead.
 */
final class Dates {
	static final int EARLY_DAYS = 10, MID_DAYS = 20;
	/** The calendar of the campaign each world belongs to, read with the world on every call. */
	private static final Map<World, Calendar> CALENDARS = new WeakHashMap<>();

	private Dates() {
	}

	static void know(World w, Calendar calendar) {
		CALENDARS.put(w, calendar);
	}

	/**
	 * A world month in the player's calendar; "Y… M…" before Day 1 or for a world with no campaign.
	 */
	static String month(World w, int month) {
		Calendar calendar = CALENDARS.get(w);
		if (calendar == null || month < WorldStore.month(0)) {
			return Chronicle.date(month);
		}
		Map<String, Object> d = calendar.dateOf((month - WorldStore.month(0)) * WorldStore.MINUTES_PER_MONTH);
		int day = ((Number) d.get("day")).intValue();
		return (day <= EARLY_DAYS ? "early " : day <= MID_DAYS ? "mid " : "late ") + d.get("month_name") + ", year "
				+ d.get("year");
	}

	/** An event's chronicle line with its month so named. */
	static String line(World w, Event e) {
		return month(w, e.month()) + ": " + ChronicleText.of(w, e);
	}
}
