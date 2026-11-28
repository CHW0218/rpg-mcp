package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * What is available at a place, and what is closed (code design stage 8, sections 0, 3, 4 and 6): a
 * fact or an event is there once it has arrived by road or been told there; a closed one only for
 * the court whose dealing it is. {@code court} is the realm whose court this is, or NONE;
 * {@code person} the key of the one asking, for what was told to them, or null; the party knows its
 * own deeds with their doer, dated when they were done, and they reach it by road like any news.
 */
record Knowledge(World w, Ledger ledger, int[][] days, int place, long minute, int court, String person,
		boolean party) {
	static final int TALK_MONTHS = 24, TALK_LEAST = 3;

	/** How a thing is known. */
	enum How {
		SAW, TOLD, HEARD
	}

	/**
	 * An event that has arrived: its id, how it is known, its line as known here, when it arrived
	 * and from how many road days away.
	 */
	record Known(int event, How how, String line, long arrival, int road) {
		String said() {
			return how.name().toLowerCase() + ": " + line;
		}
	}

	/** What the party knows where it stands, now. */
	static Knowledge party(Tx tx, long cid) {
		return of(tx, cid, WorldSync.require(WorldSync.here(tx, cid), "The party's province"), World.NONE, null, true);
	}

	static Knowledge of(Tx tx, long cid, int place, int court, String person, boolean party) {
		return new Knowledge(WorldStore.world(tx, cid), WorldStore.ledger(tx, cid), WorldStore.days(tx, cid), place,
				GameTime.currentSeq(tx, cid), court, person, party);
	}

	/** Every event that has arrived, oldest first. */
	List<Known> events() {
		List<Known> out = new ArrayList<>();
		for (int id = 0; id < w.log.size(); id++) {
			Known k = known(id);
			if (k != null && k.arrival <= minute) {
				out.add(k);
			}
		}
		return out;
	}

	/** The events that arrived after {@code from} and by {@code to}, in order of arrival. */
	List<Known> arrived(long from, long to) {
		return new Knowledge(w, ledger, days, place, to, court, person, party).events().stream()
				.filter(k -> k.arrival > from).sorted(Comparator.comparingLong(Known::arrival)).toList();
	}

	/** The event as it would be known here, with when it arrives; null if it never does. */
	Known known(int id) {
		Event e = w.log.events().get(id);
		Ledger.Done done = done(id);
		boolean closed = e.circle() == Event.Circle.CLOSED, own = party && done != null;
		if (closed && !courts(e).contains(court)) {
			return null;
		}
		int from = source(e);
		int road = from == World.NONE ? 0 : days[from][place];
		long at = done == null ? WorldStore.eventMinute(e, id)
				: own ? WorldStore.minute(done.deed().month(), done.deed().day())
						: Traces.found(w, done.deed(), (Event.Deed) w.log.events().get(done.event()));
		long arrival = !closed && road > e.reach() ? Long.MAX_VALUE : at + road * (long) WorldStore.MINUTES_PER_DAY;
		How how = closed ? How.TOLD : from == place ? How.SAW : How.HEARD;
		for (Ledger.Done t : ledger.done) {
			Deeds.Deed d = t.deed();
			if (d.kind() == Deeds.Kind.TELL && d.target() == id && d.amount() == place) {
				long told = WorldStore.minute(d.month(), d.day());
				how = told < arrival && person != null && person.equals(d.reason()) ? How.TOLD : how;
				arrival = Math.min(arrival, told);
			}
		}
		if (arrival == Long.MAX_VALUE) {
			return null;
		}
		String line = done == null || own || done.event() != id ? Dates.line(w, e)
				: Dates.month(w, e.month()) + ": " + Traces.told(w, done.deed(), (Event.Deed) e);
		return new Known(id, how, line, arrival, road);
	}

	/** Whether the event has arrived. */
	boolean has(int id) {
		Known k = known(id);
		return k != null && k.arrival <= minute;
	}

	/** The deed that logged or caused the event, or null. */
	private Ledger.Done done(int event) {
		return ledger.done.stream().filter(d -> d.event() != World.NONE && d.event() <= event && event < d.end())
				.findFirst().orElse(null);
	}

	/**
	 * The courts a closed event belongs to: those it names, but not the enemy a company is hired
	 * against.
	 */
	private static List<Integer> courts(Event e) {
		return e instanceof Event.Contract c ? List.of(c.realm(), c.company()) : e.namedRealms();
	}

	/** The named province nearest here, else the first named realm's capital, or NONE. */
	private int source(Event e) {
		if (e.namedProvinces().isEmpty()) {
			Realm r = e.namedRealms().isEmpty() ? null : w.realm(e.namedRealms().getFirst());
			return r == null ? World.NONE : r.capital;
		}
		return e.namedProvinces().stream().min(Comparator.comparingInt(p -> days[p][place])).orElseThrow();
	}

	/**
	 * What is on people's minds here (code design stage 8, section 0): open events that arrived in
	 * the last 24 months, at least the three freshest; those that touch this town or its realm
	 * first, then the nearest, the larger, the freshest. It limits what is shown, not what is
	 * known.
	 */
	List<String> talk(int limit) {
		int owner = w.provinces[place].owner;
		Predicate<Known> touches = k -> {
			Event e = w.log.events().get(k.event);
			return e.namedProvinces().contains(place) || e.namedRealms().contains(owner);
		};
		List<Known> open = events().stream().filter(k -> !closed(k))
				.sorted(Comparator.comparingLong(Known::arrival).reversed()).toList();
		long recent = minute - TALK_MONTHS * WorldStore.MINUTES_PER_MONTH;
		return open.stream().limit(Math.max(TALK_LEAST, open.stream().filter(k -> k.arrival >= recent).count()))
				.sorted(Comparator.comparing((Known k) -> !touches.test(k)).thenComparingInt(Known::road)
						.thenComparing(k -> w.log.events().get(k.event).minor())
						.thenComparing(Comparator.comparingLong(Known::arrival).reversed()))
				.limit(limit).map(Known::said).toList();
	}

	private boolean closed(Known k) {
		return w.log.events().get(k.event).circle() == Event.Circle.CLOSED;
	}

	/** The closed events this court has been told, the newest first; the first {@code limit}. */
	List<String> closed(int limit) {
		return events().reversed().stream().filter(this::closed).limit(limit).map(Known::said).toList();
	}

	/** The events known that {@code naming} accepts, oldest first. */
	List<Known> naming(Predicate<Event> naming) {
		return events().stream().filter(k -> naming.test(w.log.events().get(k.event))).toList();
	}

	/** Each fact's entries that have arrived, oldest first. */
	Map<Ledger.Key, List<Ledger.Entry>> facts() {
		Map<Ledger.Key, List<Ledger.Entry>> out = new TreeMap<>(Ledger.Key.ORDER);
		for (Ledger.Entry e : ledger.entries) {
			int road = e.where() == World.NONE ? 0 : days[e.where()][place];
			if (road <= e.key().fact().reach
					&& e.minute() + (e.base() ? 0 : road * (long) WorldStore.MINUTES_PER_DAY) <= minute) {
				out.computeIfAbsent(e.key(), k -> new ArrayList<>()).add(e);
			}
		}
		return out;
	}

	/**
	 * The facts {@code about} accepts as held here: what is so, with how old the news is, then,
	 * with {@code history}, what was so until it was replaced.
	 */
	List<String> facts(BiPredicate<Ledger.Key, Integer> about, boolean history) {
		List<String> now = new ArrayList<>(), was = new ArrayList<>();
		facts().forEach((key, known) -> {
			Ledger.Entry last = known.getLast();
			if (!about.test(key, last.value())) {
				return;
			}
			int road = last.where() == World.NONE ? 0 : days[last.where()][place];
			if (last.value() != World.NONE || key.fact() == Ledger.Fact.HOLDER) {
				now.add(say(key, last.value(), " is ") + (road == 0 ? "" : " (news " + road + " days old)"));
			}
			for (int i = 0; history && i < known.size() - 1; i++) {
				if (known.get(i).value() != World.NONE) {
					was.add(say(key, known.get(i).value(), " was ") + " until "
							+ Dates.month(w, WorldStore.month(known.get(i + 1).minute())));
				}
			}
		});
		now.addAll(was);
		return now;
	}

	private String say(Ledger.Key k, int value, String verb) {
		String subject = k.fact().province ? w.provinces[k.a()].name : w.realm(k.a()).name;
		return subject + verb + switch (k.fact()) {
		case HOLDER -> "held by " + (value == World.NONE ? "no one" : w.realm(value).name);
		case RULER -> "ruled by " + w.person(value).name;
		case FALLEN -> "fallen";
		case WAR -> "at war with " + w.realm(k.b()).name;
		case SIEGE -> "besieged by " + w.realm(value).name;
		case TROUBLE -> "troubled by " + TroubleKind.values()[k.b()].name().toLowerCase() + " ("
				+ WorldView.Scale.SEVERITY.word(value) + ")";
		};
	}

	/** A fact about the realm: its ruler, its fall, its wars, the provinces it holds as known. */
	static BiPredicate<Ledger.Key, Integer> realm(int r) {
		return (k, value) -> switch (k.fact()) {
		case RULER, FALLEN -> k.a() == r;
		case WAR -> k.a() == r || k.b() == r;
		case HOLDER -> value == r;
		default -> false;
		};
	}

	/** A fact about the province. */
	static BiPredicate<Ledger.Key, Integer> province(int p) {
		return (k, value) -> k.fact().province && k.a() == p;
	}

	/**
	 * The deeds that move a realm's regard for the party and that its court has learned of (code
	 * design stage 8, section 5). A report, a payment or a claim is made there; a deed done
	 * elsewhere counts once its named version reaches the capital, by road or by the party's
	 * telling.
	 */
	static List<Deeds.Deed> learned(Knowledge k) {
		return k.ledger.done.stream().filter(d -> {
			Realm r = Deeds.counts(d.deed()) ? k.w.realm(d.deed().realm()) : null;
			return r != null
					&& learned(new Knowledge(k.w, k.ledger, k.days, r.capital, k.minute, World.NONE, null, false), d);
		}).map(Ledger.Done::deed).toList();
	}

	static List<Deeds.Deed> learned(Tx tx, long cid) {
		return learned(of(tx, cid, World.NONE, World.NONE, null, false));
	}

	/** Standing by realm: the sum of what the deeds learned added, clamped. */
	static Map<Integer, Integer> regard(List<Deeds.Deed> learned) {
		Map<Integer, Integer> out = new TreeMap<>();
		learned.forEach(d -> out.merge(d.realm(), d.standing(), Integer::sum));
		out.replaceAll((realm, sum) -> Math.clamp(sum, -Deeds.STANDING_LIMIT, Deeds.STANDING_LIMIT));
		return out;
	}

	private static boolean learned(Knowledge court, Ledger.Done d) {
		if (d.event() == World.NONE || d.deed().kind() == Deeds.Kind.CLAIM || court.place == World.NONE) {
			return true;
		}
		Known k = court.known(d.event());
		boolean told = court.ledger.done.stream().anyMatch(t -> t.deed().kind() == Deeds.Kind.TELL
				&& t.deed().target() == d.event() && t.deed().amount() == court.place);
		return k != null && k.arrival <= court.minute && (told || d.deed().seen() == Deeds.Seen.NAMED);
	}

	/**
	 * tell: an event the party knows or a deed it did (its line or a part only it has) arrives now
	 * where the party is, told to a person there or to the place (code design stage 8, section 3).
	 */
	static Deeds.Deed tell(Tx tx, long cid, World w, int here, Bridge.Act a) {
		Deeds.check(a.to() != null && here != World.NONE, "to",
				"Tell it to a person here (name, role or person:N) or to this town by name.");
		String key = null;
		int at = WorldSync.provinceNamed(w, a.to());
		if (at == World.NONE) {
			People.Who who = People.who(tx, cid, w, "to", a.to(), null, null);
			key = who.local() != null ? who.local().worldRef() : "person:" + who.person().id;
			at = who.place(w);
		}
		Deeds.check(at == here, "to", "The party tells only where it is.");
		// The party knows what it did wherever it is.
		Knowledge party = party(tx, cid);
		List<Known> known = new ArrayList<>(party.events());
		party.ledger.done.stream().filter(d -> d.event() != World.NONE && !party.has(d.event())).forEach(
				d -> known.add(new Known(d.event(), How.SAW, Dates.line(w, w.log.events().get(d.event())), 0, 0)));
		String about = String.valueOf(a.about()).toLowerCase();
		List<Known> match = known.stream().filter(k -> k.line.toLowerCase().equals(about)).toList();
		match = match.isEmpty() ? known.stream().filter(k -> k.line.toLowerCase().contains(about)).toList() : match;
		if (match.size() != 1) {
			throw Refs.refused("about", "the line of an event the party knows, or a part of it only one has", a.about(),
					(match.isEmpty() ? known : match).reversed().stream().map(Known::line).toList());
		}
		return Deeds.made(tx, cid, w, Deeds.Kind.TELL, match.getFirst().event, at, World.NONE, 0, key, null);
	}
}
