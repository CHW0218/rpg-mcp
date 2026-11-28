package lore.strategic.people;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lore.strategic.model.Event;
import lore.strategic.model.Law;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.people.Legitimacy.How;
import lore.strategic.shared.Armies;
import lore.strategic.shared.Persons;

/** Who succeeds a ruler, and seating a ruler (stage 1 spec b.3, b.4, b.6, b.9 item 5). */
public final class Succession {
	static final Comparator<Person> ELDEST = Comparator.comparingInt((Person p) -> p.birthMonth)
			.thenComparingInt(p -> p.id);

	private Succession() {
	}

	/** The law of the realm's house's people; HORDE, COMPANY and REBELS follow NONE. */
	public static Law law(World w, Realm r) {
		return r.kind.landed() ? PeopleTuning.LAW[w.houses.get(r.house).people()] : Law.NONE;
	}

	/** The heir by the realm's law (b.3), or null. */
	public static Person successor(World w, Realm r) {
		return switch (law(w, r)) {
		case SINGLE_HEIR -> r.kin.stream().map(w::person).filter(p -> p.parent == r.ruler).min(ELDEST)
				.orElseGet(() -> cadets(w, r).stream().min(ELDEST).orElse(null));
		case ELECTIVE -> elect(w, r);
		case NONE -> null;
		};
	}

	/** The adult kin and the marshal score adm + dip + d6; the highest wins (ties: eldest). */
	private static Person elect(World w, Realm r) {
		List<Person> candidates = adults(w, r);
		Person marshal = marshal(w, r);
		if (marshal != null) {
			candidates.add(marshal);
		}
		Person best = null;
		int bestScore = 0;
		for (Person p : candidates) {
			int score = p.adm + p.dip + w.dice.d(PeopleTuning.ELECTION_DIE);
			if (best == null || score > bestScore || (score == bestScore && ELDEST.compare(p, best) < 0)) {
				best = p;
				bestScore = score;
			}
		}
		return best;
	}

	/** The successor or a new house is seated, the cadets cut to two, and the death roll made. */
	public static void rulerDied(World w, Realm r) {
		Person old = w.person(r.ruler);
		old.alive = false;
		w.stats.rulerDeaths++;
		int age = old.age(w.now());
		Law law = law(w, r);
		Person next = successor(w, r);
		double chance;
		if (next == null) {
			newHouse(w, r, old, age, law);
			chance = PeopleTuning.ROLL_NEW_HOUSE;
		} else {
			boolean child = next.parent == old.id;
			int nextAge = next.age(w.now());
			How how = law == Law.ELECTIVE ? How.CHOSEN : child ? How.CHILD : How.CADET;
			seat(w, r, next, how);
			if (nextAge < WorldTuning.ADULT_AGE) {
				w.log(new Event.Regency(w.now(), old.id, r.id, age, next.id, nextAge));
			} else {
				w.log(new Event.Succession(w.now(), old.id, r.id, age, next.id, how == How.CHOSEN));
			}
			chance = switch (how) {
			case CHOSEN -> child ? PeopleTuning.ROLL_CHOSEN_CHILD : PeopleTuning.ROLL_CHOSEN_OTHER;
			case CHILD ->
				nextAge < WorldTuning.ADULT_AGE ? PeopleTuning.ROLL_YOUNG_CHILD : PeopleTuning.ROLL_ADULT_CHILD;
			default -> PeopleTuning.ROLL_CADET;
			};
		}
		cadets(w, r).stream().sorted(ELDEST).skip(PeopleTuning.MAX_CADETS).forEach(p -> r.kin.remove((Integer) p.id));
		Pretenders.roll(w, r, chance, true);
	}

	/** No heir: the marshal, or a new person aged 20 + d20, founds a house (b.3, b.9 item 5). */
	private static void newHouse(World w, Realm r, Person old, int age, Law law) {
		Person marshal = marshal(w, r);
		Person founder = law != Law.NONE && marshal != null ? marshal
				: Persons.heir(w, r.people, WorldTuning.NEW_RULER_BASE_AGE + w.dice.d(WorldTuning.NEW_RULER_AGE_DIE));
		int oldHouse = r.house;
		Persons.foundHouse(w, founder);
		seat(w, r, founder, How.FOUNDER);
		w.log(new Event.NewHouse(w.now(), old.id, r.id, age, founder.id, founder.house));
		for (Realm k : w.landed()) {
			if (k.house == oldHouse) {
				k.throneClaims.put(r.id, w.now() + PeopleTuning.THRONE_CLAIM_MONTHS);
			}
		}
	}

	/** Seats a ruler (design B section 3) and counts the reign that ends. */
	static void seat(World w, Realm r, Person p, How how) {
		int law = law(w, r).ordinal();
		w.stats.reigns[law]++;
		w.stats.reignMonths[law] += w.now() - r.reignStart;
		w.stats.deposed[law] += how == How.USURPER || how == How.USURPER_KIN ? 1 : 0;
		Persons.crown(w, r, p);
		r.kin.remove((Integer) p.id);
		r.generals.remove((Integer) p.id);
		Armies.unlead(w, p.id);
		if (p.house == World.NONE) {
			p.house = r.house;
		}
		if (p.house != r.house) {
			r.kin.clear();
			r.house = p.house;
			r.pastPeak = false;
		}
		r.reignStart = w.now();
		r.warsWon = 0;
		r.warsLost = 0;
		r.lastSuccession = w.now();
		Legitimacy.atAccession(w, r, how);
	}

	/** A realm founded by rebels or a company: its ruler founds a house. */
	static void founded(World w, Realm r) {
		Person ruler = w.person(r.ruler);
		Persons.foundHouse(w, ruler);
		r.house = ruler.house;
		r.reignStart = w.now();
		Legitimacy.atAccession(w, r, How.FIRST);
	}

	/** The living general with the highest mil (ties: lowest id), or null. */
	static Person marshal(World w, Realm r) {
		return r.generals.stream().map(w::person)
				.max(Comparator.comparingInt((Person g) -> g.mil).thenComparingInt(g -> -g.id)).orElse(null);
	}

	/** The adult kin whose parent is not the ruler, ascending id. */
	static List<Person> cadets(World w, Realm r) {
		List<Person> out = adults(w, r);
		out.removeIf(p -> p.parent == r.ruler);
		return out;
	}

	private static List<Person> adults(World w, Realm r) {
		return new ArrayList<>(
				r.kin.stream().map(w::person).filter(p -> p.age(w.now()) >= WorldTuning.ADULT_AGE).toList());
	}
}
