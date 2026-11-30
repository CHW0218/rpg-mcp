package lore.bridge;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.report.ChronicleText;

/**
 * Where an answer points when a person or a view is asked of something (code design people, section
 * 2), in place of "has heard nothing": what was heard and how long ago, whom here to ask, where to
 * go for it, that its subject is dead, or that nobody knows.
 */
final class Answer {
	static final Map<String, Object> NONE = Map.of("answer", "none", "says",
			"nobody knows: it is yours to leave unknown");
	static final int DAYS_A_YEAR = 360;
	/** How a thing was had, by Knowledge.How. */
	private static final List<String> HOW = List.of("seen", "told", "heard");

	/**
	 * A thing asked of: its name, the facts and events about it, the realm it is or null, and the
	 * event of its death or fall, or NONE.
	 */
	record Of(String name, BiPredicate<Ledger.Key, Integer> facts, Predicate<Event> events, Realm realm, int end) {
		static Of province(World w, int p) {
			return new Of(w.provinces[p].name, Knowledge.province(p), e -> e.namedProvinces().contains(p), null,
					World.NONE);
		}

		static Of realm(World w, Realm r) {
			return new Of(r.name, Knowledge.realm(r.id), e -> e.namedRealms().contains(r.id), r,
					r.alive ? World.NONE : last(w, e -> (e instanceof Event.RealmFell x ? x.realm()
							: e instanceof Event.FellApart x ? x.realm() : World.NONE) == r.id));
		}

		/** A province, a realm or a person of the world, living or dead, by name. */
		static Of named(World w, String about) {
			int p = WorldSync.provinceNamed(w, about);
			Realm r = p == World.NONE ? People.realm(w, about).orElse(null) : null;
			Person dead = w.persons.stream().filter(x -> !x.alive && x.name.equalsIgnoreCase(about))
					.max(Comparator.comparingInt(x -> x.id)).orElse(null);
			if (p != World.NONE || r != null) {
				return p != World.NONE ? province(w, p) : realm(w, r);
			}
			Person q = dead != null && w.persons.stream().noneMatch(x -> x.alive && x.name.equalsIgnoreCase(about))
					? dead : People.person(w, about);
			return new Of(q.name, (key, value) -> key.fact() == Ledger.Fact.RULER && value == q.id,
					e -> Dates.line(w, e).contains(q.name), null,
					q.alive ? World.NONE : last(w, e -> People.died(e, q.id)));
		}
	}

	private Answer() {
	}

	/**
	 * The answer where {@code k} stands; {@code known} is whether anything was said of it there.
	 * Dead first; then hearsay, the newest heard; then the court here, which hears what the town
	 * does not; then the nearest town that has it; else none.
	 */
	static Map<String, Object> of(Knowledge k, Of about, boolean known) {
		World w = k.w();
		var m = new LinkedHashMap<String, Object>();
		List<Knowledge.Known> heard = k.naming(about.events);
		if (about.end != World.NONE) {
			Event e = w.log.events().get(about.end);
			m.put("answer", "dead");
			m.put("says", ago(w, e.month()) + ", " + ChronicleText.of(w, e));
		} else if (known || !heard.isEmpty()) {
			m.put("answer", "hearsay");
			Knowledge.Known last = heard.isEmpty() ? null : heard.getLast();
			m.put("says", last == null ? k.facts(about.facts, false).stream().findFirst().orElse(null) : last.line());
			long days = last == null ? 0 : (k.minute() - last.arrival()) / WorldStore.MINUTES_PER_DAY;
			m.put("heard", last == null ? null : HOW.get(last.how().ordinal()) + " "
					+ (days < DAYS_A_YEAR ? days + " days ago" : ago(w, WorldStore.month(last.arrival()))));
		} else {
			Province here = w.provinces[k.place()];
			Knowledge court = new Knowledge(w, k.ledger(), k.days(), here.id, k.minute(), here.owner, null, false);
			if (here.owner != World.NONE && k.court() != here.owner && !court.naming(about.events).isEmpty()) {
				Locals.Local reeve = Locals.of(w, here.id, Locals.Role.REEVE.name());
				m.put("answer", "ask");
				m.put("who", reeve.byname(w) + ", " + reeve.office(w));
				m.put("says", "the court hears what the town does not");
				return m;
			}
			int[][] roads = Seasons.roads(w, k.days());
			int go = IntStream.range(0, w.provinces.length).boxed().filter(t -> t != here.id && !w.provinces[t].wild())
					.sorted(Comparator.comparingInt(t -> roads[here.id][t]))
					.filter(t -> has(new Knowledge(w, k.ledger(), k.days(), t, k.minute(), World.NONE, null, false),
							about))
					.findFirst().orElse(World.NONE);
			if (go == World.NONE) {
				return NONE;
			}
			m.put("answer", "go");
			m.put("to", w.provinces[go].name);
			m.put("road", Say.road(roads[here.id][go]));
			m.put("says", "the news has not come this far; it is told in " + w.provinces[go].name);
		}
		m.values().removeIf(v -> v == null);
		return m;
	}

	/** A find asked of anyone but its buyer: ask the buyer here, who knows what it fetches. */
	static Map<String, Object> find(World w, int place, Things.Thing f) {
		Locals.Local buyer = place == World.NONE || w.provinces[place].wild() ? null : Locals.of(w, place, f.buyer());
		return buyer == null ? NONE : Map.of("answer", "ask", "who", buyer.byname(w) + ", " + buyer.office(w), "says",
				"the " + f.buyer() + " buys such things and knows what they fetch");
	}

	/** "141 years ago (year 59)". */
	static String ago(World w, int month) {
		int years = (w.month - month) / WorldTuning.MONTHS_PER_YEAR;
		return (years == 0 ? "this year" : years == 1 ? "a year ago" : years + " years ago") + " (year "
				+ Nature.year(month) + ")";
	}

	private static boolean has(Knowledge k, Of about) {
		return !k.facts(about.facts, false).isEmpty() || !k.naming(about.events).isEmpty();
	}

	/** The newest event that fits, or NONE. */
	private static int last(World w, Predicate<Event> fits) {
		List<Event> log = w.log.events();
		return IntStream.iterate(log.size() - 1, i -> i >= 0, i -> i - 1).filter(i -> fits.test(log.get(i))).findFirst()
				.orElse(World.NONE);
	}
}
