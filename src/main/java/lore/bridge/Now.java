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
import se.hirt.mcp.rpg.rules.Money;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.session.Calendar;
import se.hirt.mcp.rpg.session.GameTime;
import se.hirt.mcp.rpg.world.WorldService;

/**
 * The state every tool result carries (code design stage 6, section 1; stage 7, A1). It writes
 * nothing and never touches the world's dice: it runs after every tool, reads included.
 */
final class Now {
	static final int HERE_PEOPLE = 4, HERE_BANDS = 2, ASKS = 2, OPEN = 5, CHANGED = 3, MEET = 2, MAX_CHARS = 900;
	static final long SECONDS_PER_DAY = 86_400;

	/**
	 * What a `now` is built from. The world object stands for the world's revision (a rewound world
	 * is rebuilt) and the last journal entry for any change of the engine's own, such as work
	 * taken.
	 */
	private record Key(World world, long clock, long location, long journal) {
	}

	record Built(Key key, Map<String, Object> now) {
	}

	/**
	 * The last `now` built, by campaign: a function of its key alone, kept so that a read costs
	 * nothing. Used under the database lock.
	 */
	static final Map<Long, Built> BUILT = new HashMap<>();

	private Now() {
	}

	/** What was last sent whole, by campaign: a session's first is whole (CODE-DESIGN-POLISH 3). */
	private record Sent(World world, long location, long day, Object open, Object changed) {
	}

	private static final Map<Long, Sent> SENT = new HashMap<>();

	/**
	 * Whole when the place, the day, what is open or what changed differs from what was last sent
	 * whole; else the date and the place in one line. Empty without a world or outside it.
	 */
	static Optional<Object> of(Tx tx, long cid) {
		return built(tx, cid).map(now -> {
			Sent sent = new Sent(BUILT.get(cid).key.world, BUILT.get(cid).key.location,
					BUILT.get(cid).key.clock / WorldStore.MINUTES_PER_DAY, now.get("open"), now.get("changed"));
			return sent.equals(SENT.put(cid, sent)) ? now.get("date") + "; " + now.get("at") : now;
		});
	}

	private static Optional<Map<String, Object>> built(Tx tx, long cid) {
		int here = WorldSync.here(tx, cid);
		if (here == World.NONE) {
			return Optional.empty();
		}
		Key key = new Key(WorldStore.world(tx, cid), GameTime.currentSeq(tx, cid),
				tx.get("campaign", cid).lng("current_location_id"),
				tx.count("SELECT COALESCE(MAX(id), 0) FROM journal_entry WHERE campaign_id = ?", cid));
		Built last = BUILT.get(cid);
		if (last == null || !last.key.equals(key)) {
			last = new Built(key, build(tx, cid, key, here));
			BUILT.put(cid, last);
		}
		return Optional.of(last.now);
	}

	private static Map<String, Object> build(Tx tx, long cid, Key key, int here) {
		World w = key.world;
		Realm owner = w.realm(w.provinces[here].owner);
		int[][] days = WorldStore.days(tx, cid);
		Row journey = tx
				.queryOne("SELECT * FROM travel_journey WHERE campaign_id = ? AND status IN ('ACTIVE', 'INTERRUPTED')",
						cid)
				.orElse(null);
		// Out of the town, at a site or on the land, the town's people are not here (code design people, fault 2).
		boolean town = WorldService.lineage(tx, key.location).contains(WorldSync.end(WorldSync.bound(tx, cid), here));
		List<Person> people = town ? people(w, here) : List.of();
		List<String> present = new ArrayList<>(
				people.stream().limit(HERE_PEOPLE).map(p -> p.name + ", " + People.office(w, p)).toList());
		Knowledge k = Knowledge.of(tx, cid, here, World.NONE, null, false);
		String name = Name.of(k);
		present.addAll(town ? met(tx, cid, here) : List.of());
		present.addAll(name.equals(Name.STRANGERS) || !town ? List.of() : asks(w, k, here));
		Places.bands(w, here).stream().limit(HERE_BANDS).forEach(present::add);
		var m = new LinkedHashMap<String, Object>();
		m.put("date", Calendar.forCampaign(tx, cid).dateOf(key.clock).get("display"));
		m.put("season", Seasons.means(w));
		m.put("at",
				journey != null ? road(tx, journey)
						: tx.get("location", key.location).str("name") + ", "
								+ (owner == null ? "no realm" : owner.name + " (" + wars(tx, cid, owner) + ")")
								+ "; here the band is called " + name);
		m.put("here", journey != null ? leg(tx, cid, journey) : present);
		m.put("open", open(tx, cid, w));
		m.put("changed", changed(tx, cid, w, days, here, key.clock));
		m.put("roads", journey != null ? List.of() : roads(tx, cid, w, here));
		// What changed is cut first, then the roads; the people here and what binds the band are kept.
		for (String list : List.of("changed", "roads")) {
			List<String> lines = new ArrayList<>(((List<?>) m.get(list)).stream().map(String::valueOf).toList());
			while (Json.write(m).length() > MAX_CHARS && !lines.isEmpty()) {
				lines.removeLast();
				m.put(list, new ArrayList<>(lines));
			}
		}
		return m;
	}

	/**
	 * What the party came to know between the campaign's previous journal entry and now: local
	 * events of the months run and news arrived, work overtaken elsewhere, money paid (code design
	 * stage 7, A1.2). Read from the rows and the world; nothing is remembered.
	 */
	private static List<String> changed(Tx tx, long cid, World w, int[][] days, int here, long clock) {
		Row previous = tx.queryOne("SELECT id, game_seq FROM journal_entry WHERE campaign_id = ? AND game_seq IS NOT "
				+ "NULL ORDER BY id DESC LIMIT 1 OFFSET 1", cid).orElse(null);
		if (previous == null) {
			return List.of();
		}
		long since = previous.lng("game_seq");
		int first = w.log.size();
		while (first > 0 && w.log.events().get(first - 1).month() > WorldStore.month(since)) {
			first--;
		}
		List<String> lines = new ArrayList<>(News.heard(tx, cid, since, clock));
		for (Promises.Work x : Promises.of(tx, cid)) {
			if (x.open() && x.id().place() != here) {
				News.overtaking(w, x.id().place(), first).ifPresent(lines::add);
			}
		}
		tx.query("SELECT summary FROM event WHERE campaign_id = ? AND type IN ('MONEY_FLOW', 'PARTY_MEMBER_LEFT') "
				+ "AND recorded_journal_id > ? " + "ORDER BY id", cid, previous.id())
				.forEach(r -> lines.add(r.str("summary")));
		return News.capped(lines, CHANGED);
	}

	/**
	 * The wars of the party's own realm as known where it stands (stage 8 review): "at war with A,
	 * B".
	 */
	private static String wars(Tx tx, long cid, Realm owner) {
		Knowledge k = Knowledge.party(tx, cid);
		List<String> enemies = new ArrayList<>();
		k.facts().forEach((key, known) -> {
			if (key.fact() == Ledger.Fact.WAR && known.getLast().value() != World.NONE
					&& (key.a() == owner.id || key.b() == owner.id)) {
				enemies.add(k.w().realm(key.a() == owner.id ? key.b() : key.a()).name);
			}
		});
		return enemies.isEmpty() ? "at peace" : "at war with " + String.join(", ", enemies);
	}

	/** "on the road from X to Y, day n of m" (code design stage 7, A1.3). */
	private static String road(Tx tx, Row journey) {
		long total = journey.lng("total_seconds");
		return "on the road from "
				+ (journey.isNull("from_location_id") ? "here"
						: tx.get("location", journey.lng("from_location_id")).str("name"))
				+ " to " + tx.get("location", journey.lng("to_location_id")).str("name") + ", day "
				+ (journey.lng("elapsed_seconds") / SECONDS_PER_DAY + 1) + " of "
				+ (total + SECONDS_PER_DAY - 1) / SECONDS_PER_DAY;
	}

	/** What is on the leg the party is on, found by the share of the journey travelled. */
	private static List<String> leg(Tx tx, long cid, Row journey) {
		List<Map<?, ?>> legs = journey.list("route_json").stream().<Map<?, ?>> map(l -> (Map<?, ?>) l).toList();
		double travelled = (double) journey.lng("elapsed_seconds") / journey.lng("total_seconds")
				* legs.stream().mapToDouble(l -> ((Number) l.get("minutes")).doubleValue()).sum();
		Map<?, ?> on = legs.getLast();
		for (Map<?, ?> l : legs) {
			travelled -= ((Number) l.get("minutes")).doubleValue();
			if (travelled < 0) {
				on = l;
				break;
			}
		}
		return Bridge.road(tx, cid, Ref.id(on.get("from").toString(), Ref.LOCATION),
				Ref.id(on.get("to").toString(), Ref.LOCATION));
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

	/**
	 * The living local people of the province whom the party has met (code design stage 7, A1.4).
	 */
	private static List<String> met(Tx tx, long cid, int here) {
		List<String> out = new ArrayList<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.LOCAL)) {
			Row c = tx.get("character", Ref.id(b.engineRef(), Ref.CHARACTER));
			if (b.worldRef().startsWith("local:p" + here + ":") && !"DEAD".equals(c.str("life_state"))) {
				out.add(c.str("name") + ", " + b.state());
			}
		}
		return out;
	}

	/**
	 * Where the band has a name, the holders here whose want weighs 3 or more ask for it (code
	 * design wants, section 1; stage 10, section 6).
	 */
	private static List<String> asks(World w, Knowledge k, int here) {
		return Wants.of(k, here).stream().filter(x -> x.weight() >= Wants.ASKS && x.end().lead()
				&& (x.holder().person() == World.NONE || People.where(w, w.person(x.holder().person())) == here))
				.limit(ASKS)
				.map(x -> x.holder().words(w) + " asks for the band: " + sentence(x.cause()) + " (" + x.id() + ")")
				.toList();
	}

	/**
	 * What binds the band and what it holds (code design kernel, A1): work promised, with what was
	 * paid ahead; work done and still owed for, or a crown that is no more; coin the band owes;
	 * terms that hold; the things it carries and whose they are.
	 */
	private static List<String> open(Tx tx, long cid, World w) {
		List<String> out = new ArrayList<>();
		Ledger ledger = WorldStore.ledger(tx, cid);
		int swords = Work.swords(tx, cid);
		Knowledge k = Knowledge.party(tx, cid);
		for (Promises.Work x : Promises.of(tx, cid)) {
			Realm payer = w.realm(x.payer());
			String holder = x.holder().words(w);
			String line = !x.status().equals("ACCEPTED") ? null
					: x.open()
							? Wants.find(k, x.want()) == null && !x.id().end().daily()
									? x.want() + ": done by others; nothing is owed"
									: holder + " is promised " + x.want() + " (" + x.quest() + "): "
											+ Promises.terms(x.id().end().daily(), x.cp(), x.from(), holder, swords)
											+ (x.paid() > 0 ? "; " + Money.format(x.paid()) + " of it paid ahead" : "")
							: payer != null && !payer.alive ? x.want() + ": the crown that posted it is no more"
									: x.from() + " owes the band " + Money.format(x.due()) + " for " + x.want()
											+ ", paid where " + holder + " knows it done";
			if (line != null) {
				out.add(line);
			}
		}
		Hire.owed(tx, cid, w)
				.forEach(x -> out.add("the band owes " + x.holder().words(w) + " " + x.gp() + " gp of wages"));
		Things.of(tx, cid, w).stream().filter(t -> t.holder().equals(Things.BAND))
				.forEach(t -> out.add("carries " + Things.said(w, t)));
		return out.subList(0, Math.min(OPEN, out.size()));
	}

	/** The roads out, with their days. */
	private static List<String> roads(Tx tx, long cid, World w, int here) {
		Map<String, Long> bound = WorldSync.bound(tx, cid);
		return Ground.routes(w).stream().filter(r -> r.from() == here || r.to() == here).map(r -> {
			int to = r.from() == here ? r.to() : r.from();
			return w.provinces[to].name + (w.provinces[to].wild() ? ", the deep wild" : "") + " ("
					+ Ref.of(Ref.LOCATION, WorldSync.end(bound, to)) + ") " + Say.road(Seasons.days(w, here, to));
		}).toList();
	}

	/** A view's sentence without its full stop, to stand in a line. */
	private static String sentence(String s) {
		return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
	}
}
