package lore.strategic.report;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Event;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/** The chronicle: one line per event, minor events only when verbose (spec 12). */
public final class Chronicle {
	private Chronicle() {
	}

	public static List<String> lines(World w, boolean verbose) {
		List<String> out = new ArrayList<>();
		for (Event e : w.log.events()) {
			if (verbose || !e.minor()) {
				out.add(line(w, e));
			}
		}
		return out;
	}

	/** "Y{year} M{month}: " and the event's text. */
	public static String line(World w, Event e) {
		return date(e.month()) + ": " + ChronicleText.of(w, e);
	}

	/** "Y{year} M{month}". */
	public static String date(int month) {
		return "Y" + (month / WorldTuning.MONTHS_PER_YEAR + 1) + " M" + (month % WorldTuning.MONTHS_PER_YEAR + 1);
	}
}
