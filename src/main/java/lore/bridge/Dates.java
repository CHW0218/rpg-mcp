package lore.bridge;

import java.util.Map;
import java.util.WeakHashMap;
import lore.strategic.model.Event;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.report.ChronicleText;
import se.hirt.mcp.rpg.session.Calendar;

/**
 * One date (code design stage 7, A1.7 as reviewed): a month of play is named by the engine's
 * calendar at its middle, "mid December, year 202", and a deed by its own day; history before Day 1
 * names its month and year. Wording only: arrivals and the ledger keep the month's own minutes. The
 * engine's months have their own lengths and cannot be given 30 days, so the world's months are
 * placed on that calendar instead.
 */
final class Dates {
	static final int EARLY_DAYS = 10, MID_DAYS = 20;
	/**
	 * The day an event with no day of its own is named by: the calendar month most of it lies in.
	 */
	static final int MIDDLE = WorldStore.DAYS_PER_MONTH / 2;
	/** The calendar of the campaign each world belongs to, read with the world on every call. */
	private static final Map<World, Calendar> CALENDARS = new WeakHashMap<>();

	private Dates() {
	}

	static void know(World w, Calendar calendar) {
		CALENDARS.put(w, calendar);
	}

	/** A world month in the player's calendar; before Day 1, its month, year and how long ago. */
	static String month(World w, int month) {
		return day(w, month, MIDDLE);
	}

	/**
	 * A day of a world month; before Day 1, month, year and how long ago ("Y162 M1" was misread).
	 */
	static String day(World w, int month, int day) {
		Calendar calendar = CALENDARS.get(w);
		if (calendar == null || month < WorldStore.month(0)) {
			return year(month) + " (" + Say.ago(w, month) + ")";
		}
		Map<String, Object> d = calendar.dateOf(WorldStore.minute(month, day));
		int of = ((Number) d.get("day")).intValue();
		return (of <= EARLY_DAYS ? "early " : of <= MID_DAYS ? "mid " : "late ") + d.get("month_name") + ", year "
				+ d.get("year");
	}

	/**
	 * An event's chronicle line with its month so named; a deed by its own day, since a world month
	 * of 30 days can begin in the calendar month before (a deed of 22 June read "late May").
	 */
	static String line(World w, Event e) {
		return when(w, e) + ": " + ChronicleText.of(w, e);
	}

	/** The line as the engine's rows keep it: they do not age, so history has no "ago". */
	static String record(World w, Event e) {
		return (e.month() < WorldStore.month(0) ? year(e.month()) : when(w, e)) + ": " + ChronicleText.of(w, e);
	}

	/** An event's date: a deed's own day, else its month. */
	static String when(World w, Event e) {
		return day(w, e.month(), e instanceof Event.Deed d ? d.day() : MIDDLE);
	}

	private static String year(int month) {
		return Calendar.MONTHS.get(month % WorldTuning.MONTHS_PER_YEAR) + " of the year "
				+ (month / WorldTuning.MONTHS_PER_YEAR + 1);
	}
}
