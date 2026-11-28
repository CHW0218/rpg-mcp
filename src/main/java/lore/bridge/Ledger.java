package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.ToLongFunction;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;

/**
 * What is so, and since when (code design stage 8, section 2): each change of the public state from
 * the campaign's first day, noted as the world runs and rebuilt with it. It reads the world and
 * never touches its dice.
 */
final class Ledger {
	/** A standing fact, how many road days its news travels, and whether it is about a province. */
	enum Fact {
		HOLDER(Integer.MAX_VALUE, true),
		RULER(Integer.MAX_VALUE, false),
		FALLEN(Integer.MAX_VALUE, false),
		WAR(Integer.MAX_VALUE, false),
		SIEGE(20, true),
		TROUBLE(8, true);

		final int reach;
		final boolean province;

		Fact(int reach, boolean province) {
			this.reach = reach;
			this.province = province;
		}
	}

	/**
	 * A fact about province or realm {@code a}; {@code b} is the other realm of a war or the kind
	 * of a trouble.
	 */
	record Key(Fact fact, int a, int b) {
		static final Comparator<Key> ORDER = Comparator.comparing(Key::fact).thenComparingInt(Key::a)
				.thenComparingInt(Key::b);
	}

	/**
	 * The fact became {@code value} (NONE: no longer so) at {@code minute}, at province
	 * {@code where}; one of the first day's state arrives everywhere at once.
	 */
	record Entry(Key key, int value, long minute, int where, boolean base) {
	}

	/**
	 * A deed applied: the event it logged or NONE, and the end of the events it caused, which
	 * happened when it did.
	 */
	record Done(Deeds.Deed deed, int event, int end) {
	}

	final List<Entry> entries = new ArrayList<>();
	final List<Done> done = new ArrayList<>();
	private Map<Key, Integer> last;

	/** The state on the campaign's first day. */
	void base(World w) {
		last = state(w);
		last.forEach((k, v) -> entries.add(new Entry(k, v, 0, where(w, k), true)));
	}

	/**
	 * After a month has run: each change at the day of the month's first event from
	 * {@code firstEvent} naming its province or realm, else the month's first day.
	 */
	void month(World w, int firstEvent) {
		long start = (w.month - WorldStore.month(0)) * WorldStore.MINUTES_PER_MONTH;
		note(w, k -> {
			List<Event> events = w.log.events();
			for (int e = firstEvent; e < events.size(); e++) {
				if (names(events.get(e), k)) {
					return WorldStore.eventMinute(events.get(e), e);
				}
			}
			return start;
		});
	}

	/** After a deed: what it changed, on its own day. */
	void deed(World w, Deeds.Deed d, int event) {
		done.add(new Done(d, event, w.log.size()));
		note(w, k -> WorldStore.minute(d.month(), d.day()));
	}

	private void note(World w, ToLongFunction<Key> minute) {
		Map<Key, Integer> now = state(w);
		TreeMap<Key, Integer> all = new TreeMap<>(Key.ORDER);
		all.putAll(last);
		all.putAll(now);
		for (Key k : all.keySet()) {
			int value = now.getOrDefault(k, World.NONE);
			if (!Objects.equals(last.getOrDefault(k, World.NONE), value)) {
				entries.add(new Entry(k, value, minute.applyAsLong(k), where(w, k), false));
			}
		}
		last = now;
	}

	/** The public state: holders, sieges and troubles; rulers and fallen realms; wars. */
	private static Map<Key, Integer> state(World w) {
		Map<Key, Integer> m = new TreeMap<>(Key.ORDER);
		for (Province p : w.provinces) {
			put(m, new Key(Fact.HOLDER, p.id, 0), p.owner);
			put(m, new Key(Fact.SIEGE, p.id, 0), p.siege == null ? World.NONE : p.siege.besieger);
			for (Trouble t : Troubles.of(p)) {
				put(m, new Key(Fact.TROUBLE, p.id, t.kind().ordinal()), t.severity());
			}
		}
		for (Realm r : w.realms) {
			put(m, new Key(r.alive ? Fact.RULER : Fact.FALLEN, r.id, 0), r.alive ? r.ruler : r.id);
		}
		for (War war : w.wars) {
			for (int a : war.side(true)) {
				for (int b : war.side(false)) {
					put(m, new Key(Fact.WAR, Math.min(a, b), Math.max(a, b)), 1);
				}
			}
		}
		return m;
	}

	private static void put(Map<Key, Integer> m, Key k, int value) {
		if (value != World.NONE) {
			m.put(k, value);
		}
	}

	/** The province a fact is about, or its realm's capital. */
	static int where(World w, Key k) {
		return k.fact().province ? k.a() : w.realm(k.a()).capital;
	}

	private static boolean names(Event e, Key k) {
		return k.fact().province ? e.namedProvinces().contains(k.a())
				: e.namedRealms().contains(k.a()) || k.fact() == Fact.WAR && e.namedRealms().contains(k.b());
	}
}
