package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Tx;

/**
 * What reaches the party (code design stage 8, section 6) and the lines a clock advance tells (code
 * design stage 5a, section 5).
 */
final class News {
	static final int NEWS_ITEMS = 8;
	/** A clock advance's consequences tell at most this many lines. */
	static final int ADVANCE_LINES = 8;

	private News() {
	}

	/**
	 * After a day's or a month's end: work overtaken in the months run from {@code firstEvent}
	 * (MAX_VALUE if none ran), what arrived, then what follows the day's turn (code design kernel,
	 * A3).
	 */
	static List<String> advance(Tx tx, long cid, World w, long fromMinutes, long toMinutes, int firstEvent) {
		List<String> lines = new ArrayList<>(
				firstEvent != Integer.MAX_VALUE ? overtaken(tx, cid, w, firstEvent) : List.of());
		int here = WorldSync.here(tx, cid);
		if (here != World.NONE) {
			lines.addAll(heard(tx, cid, fromMinutes, toMinutes));
		}
		lines.addAll(Follow.run(tx, cid, w));
		return capped(lines, ADVANCE_LINES);
	}

	/**
	 * What reached the party's place after {@code from} and by {@code to} (code design stage 8,
	 * section 6): the larger first, each in order of arrival.
	 */
	static List<String> heard(Tx tx, long cid, long from, long to) {
		Knowledge k = Knowledge.party(tx, cid);
		return k.arrived(from, to).stream().filter(n -> WorldView.shown(k.w().log.events().get(n.event())))
				.sorted(Comparator.comparing(n -> k.w().log.events().get(n.event()).minor())).map(Knowledge.Known::line)
				.toList();
	}

	/**
	 * After months have run: work promised whose thing ended by another cause is overtaken, with
	 * the event that did it. Returns a line for each.
	 */
	static List<String> overtaken(Tx tx, long cid, World w, int firstEvent) {
		List<String> lines = new ArrayList<>();
		for (Promises.Work x : Promises.of(tx, cid)) {
			Leads.Id lid = x.id();
			Province p = w.provinces[lid.place()];
			boolean gone = lid.end() == Wants.End.SETTLE
					? Troubles.of(p).stream().noneMatch(t -> t.kind().name().equalsIgnoreCase(lid.tag()))
					: lid.end() == Wants.End.CLEAR && p.lair() == null;
			if (x.open() && gone) {
				overtaking(w, p.id, firstEvent).ifPresent(lines::add);
			}
		}
		return lines;
	}

	/**
	 * "Overtaken: {line}" of the last event from {@code firstEvent} that ended a province's trouble
	 * or lair.
	 */
	static Optional<String> overtaking(World w, int province, int firstEvent) {
		List<Event> events = w.log.events();
		return events.subList(Math.min(firstEvent, events.size()), events.size()).reversed().stream()
				.filter(e -> e.namedProvinces().contains(province)
						&& (e instanceof Event.TroubleEnded || e instanceof Event.LairCleared))
				.findFirst().map(e -> "Overtaken: " + Dates.line(w, e));
	}

	/** At most {@code max} lines, then how many more. */
	static List<String> capped(List<String> lines, int max) {
		if (lines.size() > max) {
			int more = lines.size() - max;
			lines.subList(max, lines.size()).clear();
			lines.add("and " + more + " more: see world:VIEW here");
		}
		return lines;
	}

	/** HERE's news: what came from elsewhere, newest arrival first; the first {@code limit}. */
	static List<Map<String, Object>> news(Knowledge k, int limit) {
		return k.events().stream().filter(n -> n.how() != Knowledge.How.SAW)
				.sorted(Comparator.comparingLong(Knowledge.Known::arrival).reversed()).limit(limit).map(n -> {
					var m = new LinkedHashMap<String, Object>();
					m.put("text", n.line());
					m.put("days_ago", (k.minute() - n.arrival()) / WorldStore.MINUTES_PER_DAY);
					return (Map<String, Object>) m;
				}).toList();
	}
}
