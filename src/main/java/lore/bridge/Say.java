package lore.bridge;

import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/**
 * A figure is said with its unit and what it measures, a date with how long ago (CODE-DESIGN-POLISH
 * 3): what results said as codes was misread a third of the time.
 */
final class Say {
	private Say() {
	}

	/** "1 day", "3 days", "1,050 men". */
	static String count(long n, String unit) {
		return String.format("%,d", n) + " " + unit + (n == 1 ? "" : "s");
	}

	/** How long before the world's present a world month was: "this month", "3 months ago". */
	static String ago(World w, int month) {
		int months = w.month - month, years = months / WorldTuning.MONTHS_PER_YEAR;
		return months <= 0 ? "this month" : years > 0 ? count(years, "year") + " ago" : count(months, "month") + " ago";
	}

	/** Road from here: "here", "3 days' road". */
	static String road(int days) {
		return days == 0 ? "here" : days == 1 ? "a day's road" : count(days, "day") + "' road";
	}
}
