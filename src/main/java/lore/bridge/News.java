package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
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

	private News() {
	}

	/**
	 * After a day's or a month's end: hands who left unpaid, quests overtaken in the months run
	 * from {@code firstEvent} (MAX_VALUE if none ran), what arrived; a dropped bounty is answered
	 * for where it was posted.
	 */
	static List<String> advance(Tx tx, long cid, World w, long fromMinutes, long toMinutes, int firstEvent) {
		List<String> lines = new ArrayList<>(Hire.leave(tx, cid, w));
		lines.addAll(firstEvent != Integer.MAX_VALUE ? overtaken(tx, cid, w, firstEvent) : List.of());
		int here = WorldSync.here(tx, cid);
		if (here != World.NONE) {
			lines.addAll(heard(tx, cid, fromMinutes, toMinutes));
			dropped(tx, cid, w, here);
		}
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
	 * After months have run: a taken lead whose thing ended by another cause is overtaken, with the
	 * event that did it. Returns a line for each.
	 */
	static List<String> overtaken(Tx tx, long cid, World w, int firstEvent) {
		List<String> lines = new ArrayList<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			Leads.Id lid = Leads.Id.parse(b.worldRef());
			Province p = w.provinces[lid.place()];
			boolean gone = lid.end() == Wants.End.SETTLE
					? Troubles.of(p).stream().noneMatch(t -> t.kind().name().equalsIgnoreCase(lid.tag()))
					: lid.end() == Wants.End.CLEAR && p.lair() == null;
			if (b.state().equals(Work.State.TAKEN.name()) && gone) {
				String line = overtaking(w, p.id, firstEvent).orElse("Overtaken: " + p.name + ".");
				Binds.state(tx, b, Work.State.OVERTAKEN.name());
				Work.quest(tx, cid, b.engineRef(), "summary", line);
				lines.add(line);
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

	/**
	 * A dropped bounty lowers the payer's opinion when the party stands where it would have
	 * reported.
	 */
	static void dropped(Tx tx, long cid, World w, int here) {
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			if (!b.state().equals(Work.State.DROPPED.name())) {
				continue;
			}
			Map<String, Object> rewards = tx.get("quest", Ref.id(b.engineRef(), "quest")).map("payload_json");
			Realm r = People.realm(w, String.valueOf(((Map<?, ?>) rewards.get("rewards")).get("from"))).orElse(null);
			if (r == null) {
				Binds.state(tx, b, Work.State.DONE.name());
			} else if (here == Leads.Id.parse(b.worldRef()).province() || here == r.capital) {
				WorldStore.act(tx, cid, Deeds.made(tx, cid, w, Deeds.Kind.STANDING, r.id, 0, r.id,
						Work.DROPPED_STANDING, "a bounty taken and dropped", null));
				Binds.state(tx, b, Work.State.DONE.name());
			}
		}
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
