package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.report.Chronicle;
import se.hirt.mcp.rpg.persistence.Tx;

/**
 * What reaches the party: news by road (code design stage 3, section 1) and the lines a clock
 * advance tells (code design stage 5a, section 5).
 */
final class News {
	static final int NEWS_MONTHS = 12, NEWS_ITEMS = 8, SMALL_NEWS_DAYS = 8;
	/** A clock advance's consequences tell at most this many lines. */
	static final int ADVANCE_LINES = 8;

	private News() {
	}

	/**
	 * After a day's or a month's end: quests overtaken, the local events of the months run from
	 * {@code firstEvent} (MAX_VALUE if none ran), the news that arrived; a dropped bounty is
	 * answered for where it was posted.
	 */
	static List<String> advance(Tx tx, long cid, World w, long fromMinutes, long toMinutes, int firstEvent) {
		List<String> lines = new ArrayList<>(
				firstEvent != Integer.MAX_VALUE ? Work.overtaken(tx, cid, w, firstEvent) : List.of());
		int here = WorldSync.here(tx, cid);
		if (here != World.NONE) {
			lines.addAll(heard(w, WorldStore.days(tx, cid), here, firstEvent, fromMinutes, toMinutes));
			Work.dropped(tx, cid, w, here);
		}
		return capped(lines, ADVANCE_LINES);
	}

	/**
	 * The events from {@code firstEvent} that name the province or its owner, then the news that
	 * reached it between the two clock values.
	 */
	static List<String> heard(World w, int[][] days, int here, int firstEvent, long fromMinutes, long toMinutes) {
		List<String> lines = new ArrayList<>();
		int owner = w.provinces[here].owner;
		for (Event e : w.log.events().subList(Math.min(firstEvent, w.log.size()), w.log.size())) {
			if (!e.minor() && WorldView.shown(e)
					&& (e.namedProvinces().contains(here) || e.namedRealms().contains(owner))) {
				lines.add(Chronicle.line(w, e));
			}
		}
		List<Map<String, Object>> before = news(w, days, here, fromMinutes);
		news(w, days, here, toMinutes).stream().map(n -> n.get("text"))
				.filter(t -> before.stream().noneMatch(n -> n.get("text").equals(t)))
				.forEach(t -> lines.add((String) t));
		return lines;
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

	/**
	 * HERE's news: the events of the last 12 months not naming the province or its owner that have
	 * reached it by road, newest arrival first (code design stage 3, section 1).
	 */
	static List<Map<String, Object>> news(World w, int[][] days, int id, long clock) {
		record Heard(long arrival, String text) {
		}
		int owner = w.provinces[id].owner;
		List<Heard> heard = new ArrayList<>();
		List<Event> events = w.log.events();
		for (int e = events.size() - 1; e >= 0 && events.get(e).month() > w.month - NEWS_MONTHS; e--) {
			Event event = events.get(e);
			int from = source(w, days, event, id);
			if (from == World.NONE || !WorldView.shown(event) || event.namedProvinces().contains(id)
					|| event.namedRealms().contains(owner) || (event.minor() && days[from][id] > SMALL_NEWS_DAYS)) {
				continue;
			}
			long arrival = WorldStore.eventMinute(event, e) + days[from][id] * (long) WorldStore.MINUTES_PER_DAY;
			if (arrival <= clock) {
				heard.add(new Heard(arrival, Chronicle.line(w, event)));
			}
		}
		return heard.stream().sorted(Comparator.comparingLong(Heard::arrival).reversed()).limit(NEWS_ITEMS).map(h -> {
			var m = new LinkedHashMap<String, Object>();
			m.put("text", h.text);
			m.put("days_ago", (clock - h.arrival) / WorldStore.MINUTES_PER_DAY);
			return (Map<String, Object>) m;
		}).toList();
	}

	/** The named province nearest to {@code to}, else the first named realm's capital, or NONE. */
	private static int source(World w, int[][] days, Event e, int to) {
		if (e.namedProvinces().isEmpty()) {
			Realm r = e.namedRealms().isEmpty() ? null : w.realm(e.namedRealms().getFirst());
			return r == null ? World.NONE : r.capital;
		}
		return e.namedProvinces().stream().min(Comparator.comparingInt(p -> days[p][to])).orElseThrow();
	}

	/**
	 * The party knows a far place only as it was this many road days ago; absent outside the world.
	 */
	static Map<String, Object> newsDays(Map<String, Object> view, int here, int[][] roads, int province) {
		if (here != World.NONE && province != World.NONE) {
			view.put("news_days", roads[here][province]);
		}
		return view;
	}
}
