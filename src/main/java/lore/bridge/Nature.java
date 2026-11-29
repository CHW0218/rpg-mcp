package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lore.ground.Place;
import lore.strategic.model.Dice;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.SeededDice;
import lore.strategic.model.Trait;
import lore.strategic.model.Value;
import lore.strategic.model.Ways;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.report.ChronicleText;
import lore.strategic.shared.Names;

/**
 * Why a thing of the world is as it is (code design nature, section 1): the events that made it and
 * that it lived through, the place around it, its people's ways, then its own seed. {@code causes}
 * are the months of the events it rests on, against which what is written of it is checked.
 */
record Nature(String madeBy, List<String> livedThrough, List<String> setting, String people, String mark,
		List<String> temper, String apart, List<String> rules, String byname, List<Integer> causes) {
	static final int LIVED = 3, CHILDHOOD_YEARS = 12, LONG_REIGN_YEARS = 20, RULES = 2, APART_ODDS = 4;
	static final double LESS = 0.8, OVER = 1.1;
	/** The kinds of event a thing lives through, gravest first; others are not counted. */
	private static final List<Class<? extends Event>> GRAVEST_FIRST = List.of(Event.RealmFell.class,
			Event.SiegeWon.class, Event.Plague.class, Event.Usurped.class, Event.Coup.class, Event.Revolt.class,
			Event.Expelled.class, Event.Partition.class, Event.LostToWild.class, Event.HordeSettled.class,
			Event.GreatIncursion.class, Event.Incursion.class, Event.Battle.class, Event.LeaderKilled.class,
			Event.Peace.class, Event.Annexed.class, Event.Defected.class, Event.RevoltCrushed.class,
			Event.FellApart.class, Event.PretenderRose.class, Event.PretenderFell.class, Event.WarDeclared.class,
			Event.NewHouse.class, Event.Regency.class, Event.Succession.class, Event.RealmFounded.class,
			Event.Bankrupt.class, Event.LairFormed.class, Event.Uncovered.class);
	/** What follows from temper in dealings (stage 9, section 6, said aloud). */
	private static final List<Map.Entry<Trait, String>> DEALINGS = List.of(
			Map.entry(Trait.GRASPING, "offers less than the going rate"),
			Map.entry(Trait.OPEN_HANDED, "pays a little over"),
			Map.entry(Trait.SUSPICIOUS, "does not deal with strangers: the band must be known to their realm"),
			Map.entry(Trait.TRUSTING, "takes a stranger's word"),
			Map.entry(Trait.WRATHFUL, "does not forgive a broken bargain"),
			Map.entry(Trait.PATIENT, "lets a slight pass once"),
			Map.entry(Trait.PROUD, "does not raise an offer once made"), Map.entry(Trait.HUMBLE, "can be argued up"),
			Map.entry(Trait.PLAIN, "says what the work is and what it risks"),
			Map.entry(Trait.GUARDED, "says less than they know"));

	Map<String, Object> view() {
		var m = new LinkedHashMap<String, Object>();
		m.put("byname", byname);
		m.put("made_by", madeBy);
		m.put("lived_through", livedThrough);
		m.put("setting", setting);
		m.put("people", people);
		m.put("mark", mark);
		m.put("temper", temper);
		m.put("apart", apart);
		m.put("rules", rules);
		m.values().removeIf(v -> v == null || v instanceof List<?> l && l.isEmpty());
		return m;
	}

	/**
	 * A person of the world: what names them or their realm since twelve; the mark by the order of
	 * section 2: the throne taken by force, overthrown or exiled, a war won or lost as ruler, a
	 * child on the throne, a long reign, else the gravest thing lived through.
	 */
	static Nature of(World w, Person p) {
		Realm r = People.serving(w, p);
		boolean rules = r != null && r.ruler == p.id && r.kind.landed();
		List<Integer> lived = lived(w,
				e -> !e.minor()
						&& (r != null && e.namedRealms().contains(r.id) || ChronicleText.of(w, e).contains(p.name)),
				p.birthMonth + CHILDHOOD_YEARS * WorldTuning.MONTHS_PER_YEAR);
		int made = last(w, e -> crowned(e, p.id));
		int force = last(w, e -> e instanceof Event.Usurped u && u.pretender() == p.id
				|| e instanceof Event.Coup c && c.seized() && c.candidate() == p.id);
		int fled = last(w, e -> e instanceof Event.Usurped u && u.old() == p.id);
		int war = rules ? last(w, e -> e instanceof Event.Peace x && x.month() >= r.reignStart
				&& (x.winner() == r.id || x.loser() == r.id)) : World.NONE;
		int cause = Stream.of(force, fled, war).filter(i -> i != World.NONE).findFirst().orElse(World.NONE);
		String mark = cause != World.NONE ? line(w, cause, p.birthMonth)
				: p.exiledFrom != World.NONE ? "lives in exile from " + w.realm(p.exiledFrom).name
						: rules && r.regency ? "rules as a child, under a regency"
								: rules && w.month - r.reignStart >= LONG_REIGN_YEARS * WorldTuning.MONTHS_PER_YEAR
										? "has ruled " + r.name + " since year " + year(r.reignStart)
										: lived.isEmpty() ? null : line(w, lived.getFirst(), p.birthMonth);
		int at = People.where(w, p);
		Dice dice = new SeededDice(Objects.hash(w.seed, p.id, APART_ODDS));
		return new Nature(made == World.NONE ? null : Dates.line(w, w.log.events().get(made)),
				lines(w, lived, p.birthMonth), at == World.NONE ? List.of() : Mood.setting(w, w.provinces[at]),
				people(w, p.people), mark, words(p.temper), apart(dice, w.ways[p.people], p.people), rules(p.temper),
				null, months(w, Stream.of(lived.stream(), Stream.of(made, cause))));
	}

	/**
	 * A town's officers, hands and heads of houses, as one set: a hand's mark is the cause that put
	 * them there and its past what made them (code design people, section 1); the others have as
	 * mark the gravest thing their province did to them since twelve that no one before them in the
	 * set has as theirs, failing that their years in office.
	 */
	static List<Nature> of(World w, Province p, List<Locals.Local> set) {
		List<Integer> events = lived(w, e -> e.namedProvinces().contains(p.id), Integer.MIN_VALUE);
		List<String> setting = Mood.setting(w, p);
		Set<Integer> taken = new TreeSet<>();
		List<Nature> out = new ArrayList<>();
		for (Locals.Local l : set) {
			int birth = w.month - l.age() * WorldTuning.MONTHS_PER_YEAR;
			List<Integer> mine = events.stream()
					.filter(i -> w.log.events().get(i).month() >= birth + CHILDHOOD_YEARS * WorldTuning.MONTHS_PER_YEAR)
					.toList();
			boolean hand = l.role() == Locals.Role.SELLSWORD;
			int mark = hand ? World.NONE : mine.stream().filter(taken::add).findFirst().orElse(World.NONE);
			out.add(new Nature(l.past() == null ? null : l.past().text(), lines(w, mine, birth), setting,
					people(w, l.people()),
					hand ? l.cause()
							: mark != World.NONE ? line(w, mark, birth)
									: "has been " + l.office(w) + " since year " + year(l.since()),
					words(l.temper()), l.apart(), rules(l.temper()), l.byname(w),
					months(w, Stream.of(mine.stream(), Stream.of(mark)))));
		}
		return out;
	}

	/** A town: made by its present owner's taking of it; its mark the gravest of its lines. */
	static Nature of(World w, Province p) {
		int made = last(w, e -> e.month() == p.ownerSince && e.namedProvinces().contains(p.id)
				&& e.namedRealms().contains(p.owner));
		return of(w, p, made, World.NONE, p.majority(), List.of(), false);
	}

	/** A site: its cause is its mark; whose it is and what follows, from what it holds. */
	static Nature of(World w, Place site, int people, List<String> rules) {
		return of(w, w.provinces[site.province()], site.cause(), site.since(), people, rules, true);
	}

	private static Nature of(
		World w, Province p, int made, int since, int people, List<String> rules, boolean madeIsMark) {
		List<Integer> lived = lived(w, e -> e.namedProvinces().contains(p.id), since).stream().filter(i -> i != made)
				.toList();
		boolean graver = !madeIsMark && !lived.isEmpty()
				&& (made == World.NONE || rank(w.log.events().get(lived.getFirst())) < rank(w.log.events().get(made)));
		int mark = graver ? lived.getFirst() : made;
		return new Nature(made == World.NONE ? null : Dates.line(w, w.log.events().get(made)),
				lines(w, lived, World.NONE), Mood.setting(w, p), people(w, people),
				mark == World.NONE ? null : Dates.line(w, w.log.events().get(mark)), List.of(), null, rules, null,
				months(w, Stream.of(lived.stream(), Stream.of(made))));
	}

	/**
	 * "the Dwer honour lineage, valour and craft and scorn thrift and cunning; they hold 2 realms"
	 */
	static String people(World w, int people) {
		Ways ways = w.ways[people];
		long realms = w.landed().stream().filter(r -> r.people == people).count();
		return "the " + Names.people(people) + " honour " + and(ways.honours()) + " and scorn " + and(ways.scorns())
				+ "; they hold " + (realms == 0 ? "no realm" : realms + (realms == 1 ? " realm" : " realms"));
	}

	/** One in four: a value they honour that their people scorns, or scorn that it honours. */
	static String apart(Dice dice, Ways ways, int people) {
		if (dice.d(APART_ODDS) != 1) {
			return null;
		}
		boolean honours = dice.d(2) == 1;
		Value v = dice.pick(honours ? ways.scorns() : ways.honours());
		return (honours ? "honours " : "scorns ") + word(v) + ", which the " + Names.people(people)
				+ (honours ? " scorn" : " honour");
	}

	static int year(int month) {
		return Math.floorDiv(month, WorldTuning.MONTHS_PER_YEAR) + 1;
	}

	/**
	 * The events since {@code from} that count and {@code naming} accepts, gravest then newest
	 * first.
	 */
	private static List<Integer> lived(World w, Predicate<Event> naming, int from) {
		List<Event> log = w.log.events();
		return IntStream.range(0, log.size())
				.filter(i -> log.get(i).month() >= from && counts(log.get(i)) && naming.test(log.get(i))).boxed()
				.sorted(Comparator.comparingInt((Integer i) -> rank(log.get(i))).thenComparing(i -> -i)).toList();
	}

	/** Of a kind that counts and not minor; a town taken always counts for those who live there. */
	private static boolean counts(Event e) {
		return rank(e) >= 0 && (!e.minor() || e instanceof Event.SiegeWon);
	}

	private static int rank(Event e) {
		return GRAVEST_FIRST.indexOf(e.getClass());
	}

	/** The newest event that fits, or NONE. */
	private static int last(World w, Predicate<Event> fits) {
		List<Event> log = w.log.events();
		return IntStream.iterate(log.size() - 1, i -> i >= 0, i -> i - 1).filter(i -> fits.test(log.get(i))).findFirst()
				.orElse(World.NONE);
	}

	/** The event's chronicle line; with the person's age then, if a birth month is given. */
	private static String line(World w, int event, int birth) {
		Event e = w.log.events().get(event);
		return Dates.line(w, e) + (birth == World.NONE ? ""
				: " (aged " + Math.floorDiv(e.month() - birth, WorldTuning.MONTHS_PER_YEAR) + ")");
	}

	private static List<String> lines(World w, List<Integer> events, int birth) {
		return events.stream().limit(LIVED).map(i -> line(w, i, birth)).toList();
	}

	private static List<Integer> months(World w, Stream<Stream<Integer>> events) {
		return events.flatMap(s -> s).filter(i -> i != World.NONE).map(i -> w.log.events().get(i).month()).toList();
	}

	/** Whether the person came to a throne by the event. */
	private static boolean crowned(Event e, int person) {
		return switch (e) {
		case Event.Succession x -> x.heir() == person;
		case Event.Regency x -> x.heir() == person;
		case Event.NewHouse x -> x.newRuler() == person;
		case Event.Usurped x -> x.pretender() == person;
		case Event.Coup x -> x.seized() && x.candidate() == person;
		case Event.RealmFounded x -> x.ruler() == person;
		default -> false;
		};
	}

	private static List<String> words(Set<Trait> temper) {
		return temper.stream().map(t -> t == Trait.PLAIN ? "plain-spoken" : t.name().toLowerCase().replace('_', '-'))
				.toList();
	}

	/**
	 * What a holder's nature does to a sum: "offers less than the going rate", "pays a little
	 * over".
	 */
	static double dealing(Set<Trait> temper) {
		List<String> rules = rules(temper);
		return rules.contains(rule(Trait.GRASPING)) ? LESS : rules.contains(rule(Trait.OPEN_HANDED)) ? OVER : 1;
	}

	static List<String> rules(Set<Trait> temper) {
		return DEALINGS.stream().filter(d -> temper.contains(d.getKey())).limit(RULES).map(Map.Entry::getValue)
				.toList();
	}

	/** The rule a trait gives in dealings. */
	static String rule(Trait t) {
		return DEALINGS.stream().filter(d -> d.getKey() == t).findFirst().orElseThrow().getValue();
	}

	static String word(Value v) {
		return v.name().toLowerCase();
	}

	private static String and(List<Value> values) {
		List<String> w = values.stream().map(Nature::word).toList();
		return String.join(", ", w.subList(0, w.size() - 1)) + " and " + w.getLast();
	}
}
