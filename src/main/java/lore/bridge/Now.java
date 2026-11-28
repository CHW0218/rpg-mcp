package lore.bridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * The state every tool result carries (code design stage 6, section 1). It writes nothing and never
 * touches the world's dice: it runs after every tool, reads included.
 */
final class Now {
	static final int HERE_PEOPLE = 4, HERE_BANDS = 2, OPEN = 5, CHANGED = 3, MEET = 2, MAX_CHARS = 900;

	/**
	 * What a `now` is built from. The world object stands for the world's revision (a rewound world
	 * is rebuilt) and the last journal entry for any change of the engine's own, such as work
	 * taken.
	 */
	private record Key(World world, long clock, long location, long journal) {
	}

	/** The last `now` shown, and the size of the world's log then: what was new is told once. */
	private record Shown(Key key, int events, Map<String, Object> now) {
	}

	/** By campaign id, in memory only: a read cannot write. Used under the database lock. */
	private static final Map<Long, Shown> SHOWN = new HashMap<>();

	private Now() {
	}

	/** Empty for a campaign without a world or a party outside it. */
	static Optional<Map<String, Object>> of(Tx tx, long cid) {
		int here = WorldSync.here(tx, cid);
		if (here == World.NONE) {
			return Optional.empty();
		}
		World w = WorldStore.world(tx, cid);
		Row campaign = tx.get("campaign", cid);
		Key key = new Key(w, GameTime.currentSeq(tx, cid), campaign.lng("current_location_id"),
				tx.count("SELECT COALESCE(MAX(id), 0) FROM journal_entry WHERE campaign_id = ?", cid));
		Shown last = SHOWN.get(cid);
		if (last != null && last.key.equals(key)) {
			var now = new LinkedHashMap<>(last.now);
			now.put("changed", List.of());
			return Optional.of(now);
		}
		Map<String, Object> now = build(tx, cid, key, here, last == null || last.key.world != w ? null : last);
		SHOWN.put(cid, new Shown(key, w.log.size(), now));
		return Optional.of(now);
	}

	private static Map<String, Object> build(Tx tx, long cid, Key key, int here, Shown last) {
		World w = key.world;
		Realm owner = w.realm(w.provinces[here].owner);
		int[][] days = WorldStore.days(tx, cid);
		List<Person> people = people(w, here);
		List<String> present = new ArrayList<>(
				people.stream().limit(HERE_PEOPLE).map(p -> p.name + ", " + People.office(w, p)).toList());
		Places.bands(w, here).stream().limit(HERE_BANDS).forEach(present::add);
		var m = new LinkedHashMap<String, Object>();
		m.put("date", WorldStore.date(w, key.clock));
		m.put("at", tx.get("location", key.location).str("name") + ", "
				+ (owner == null ? "no realm" : owner.name + " (" + WorldView.wars(w, owner) + ")"));
		m.put("here", present);
		m.put("open", open(tx, cid));
		m.put("changed", last == null ? List.of()
				: News.capped(News.heard(w, days, here, last.events, last.key.clock, key.clock), CHANGED));
		m.put("can", can(tx, cid, w, days, here, people));
		for (String list : List.of("changed", "open", "here")) {
			List<?> lines = new ArrayList<>((List<?>) m.get(list));
			while (Json.write(m).length() > MAX_CHARS && !lines.isEmpty()) {
				lines.removeLast();
				m.put(list, new ArrayList<>(lines));
			}
		}
		return m;
	}

	/** Rulers at their seat and leaders with their army in the province, by realm. */
	private static List<Person> people(World w, int here) {
		List<Person> out = new ArrayList<>();
		for (Realm r : w.living()) {
			Stream.concat(Stream.of(r.ruler), r.generals.stream()).map(w::person)
					.filter(p -> p != null && People.where(w, p) == here).forEach(out::add);
		}
		return out;
	}

	/** Work taken and not resolved, then work resolved and not reported, with where. */
	private static List<String> open(Tx tx, long cid) {
		List<String> out = new ArrayList<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			boolean taken = b.state().equals(Work.State.TAKEN.name());
			if (!taken && !b.state().equals(Work.State.RESOLVED.name())) {
				continue;
			}
			if (b.engineRef() == null) {
				out.add(b.worldRef() + ": done, to be reported");
				continue;
			}
			Row q = tx.get("quest", Ref.id(b.engineRef(), "quest"));
			Map<String, Object> quest = q.map("payload_json");
			Object notes = quest.get("notes");
			out.add(sentence(q.str("title")) + ": "
					+ (taken ? "to be dealt with" + (notes == null ? "" : ", then " + notes)
							: quest.get("objective")
									+ (quest.get("rewards") instanceof Map<?, ?> r ? ", pay " + r.get("coin") : ""))
					+ " (" + b.engineRef() + ")");
		}
		return out.subList(0, Math.min(OPEN, out.size()));
	}

	/** The nearest work not yet taken, who can be met here, and the roads out with their days. */
	private static List<String> can(Tx tx, long cid, World w, int[][] days, int here, List<Person> people) {
		Map<String, Long> bound = WorldSync.bound(tx, cid);
		List<String> out = new ArrayList<>();
		Leads.of(w, bound, days, here, Leads.DEFAULT_DAYS, Deeds.rows(tx, cid)).stream()
				.filter(l -> Work.takeable(tx, cid, (String) l.get("id"))).findFirst()
				.ifPresent(l -> out.add("take: " + sentence((String) l.get("what")) + " (" + l.get("id") + ")"));
		people.stream().limit(MEET).forEach(p -> out.add("meet: " + p.name));
		out.add("go: "
				+ String.join(", ", Ground.routes(w).stream().filter(r -> r.from() == here || r.to() == here).map(r -> {
					int to = r.from() == here ? r.to() : r.from();
					return w.provinces[to].name + " (" + Ref.of(Ref.LOCATION, WorldSync.end(bound, to)) + ") "
							+ r.days() + " days";
				}).toList()));
		return out;
	}

	/** A view's sentence without its full stop, to stand in a line. */
	private static String sentence(String s) {
		return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
	}
}
