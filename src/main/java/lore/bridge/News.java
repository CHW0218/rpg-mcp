package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * What reaches the party (code design stage 8, section 6) and the lines a clock advance tells (code
 * design stage 5a, section 5).
 */
final class News {
	static final int NEWS_ITEMS = 8;
	/** A clock advance's consequences tell at most this many lines. */
	static final int ADVANCE_LINES = 8;
	/** News from this many days of road or fewer is near. */
	static final int NEAR_DAYS = 4;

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

	/** What reached the band from then to now (POLISH 3): of those met, from near, from afar. */
	static Bridge.Learned learned(Tx tx, long cid, long from, long to) {
		Knowledge k = Knowledge.party(tx, cid);
		List<String> met = Stream.of(Binds.Kind.LOCAL, Binds.Kind.PERSON)
				.flatMap(kind -> Binds.all(tx, cid, kind).stream())
				.map(b -> tx.get("character", Ref.id(b.engineRef(), Ref.CHARACTER)).str("name")).toList();
		List<String> people = new ArrayList<>(), near = new ArrayList<>(), far = new ArrayList<>();
		List<String> came = Redress.came(tx, cid, from, to);
		for (Knowledge.Known n : k.arrived(from, to)) {
			if (WorldView.shown(k.w().log.events().get(n.event())) && came.stream().noneMatch(n.line()::endsWith)) {
				(met.stream().anyMatch(n.line()::contains) ? people : n.road() <= NEAR_DAYS ? near : far).add(n.line());
			}
		}
		return new Bridge.Learned(came, people, near, far);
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
					m.put("heard", Say.count((k.minute() - n.arrival()) / WorldStore.MINUTES_PER_DAY, "day") + " ago");
					return (Map<String, Object>) m;
				}).toList();
	}
}
