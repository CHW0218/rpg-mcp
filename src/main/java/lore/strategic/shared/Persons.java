package lore.strategic.shared;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import lore.strategic.model.Dice;
import lore.strategic.model.House;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.Value;
import lore.strategic.model.Ways;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/**
 * Creating people (spec 2.4). Dice order for every person: age (if rolled), mil, dip, adm, temper,
 * zealot, name.
 */
public final class Persons {
	private Persons() {
	}

	/** A stat: d4 + d4 - 2. */
	public static int stat(Dice dice) {
		return dice.d(WorldTuning.STAT_DIE) + dice.d(WorldTuning.STAT_DIE) - WorldTuning.STAT_OFFSET;
	}

	/** A ruler of the given age: three rolled stats and the zealot roll. */
	public static Person ruler(World w, int people, int age) {
		Person p = rolled(w, people, age, stat(w.dice));
		p.zealot = zealot(w, p);
		p.name = Names.person(w, people);
		return p;
	}

	/** An heir of the given age; the zealot roll waits until the heir is crowned. */
	public static Person heir(World w, int people, int age) {
		Person p = rolled(w, people, age, stat(w.dice));
		p.name = Names.person(w, people);
		return p;
	}

	/** A KINGDOM's general: aged 25 + d15, mil d6, then an ambition; named unlike the ruler. */
	public static Person general(World w, Realm r) {
		Person p = leader(w, r.people, w.dice.d(WorldTuning.GENERAL_MIL_DIE));
		p.ambition = ambition(w.dice, p);
		p.name = Names.unlike(w, p.name, r.people, false, List.of(w.person(r.ruler).name));
		return p;
	}

	/**
	 * d4 - 1 (stage 1 spec b.1), +1 if restless and -1 if content, within 0 to 3 (stage 9, 5.2).
	 */
	public static int ambition(Dice dice, Person p) {
		int rolled = dice.d(WorldTuning.AMBITION_DIE) - WorldTuning.AMBITION_OFFSET;
		return Math.clamp(rolled + WorldTuning.AMBITION_TEMPER[side(p.temper, Trait.RESTLESS)], 0,
				WorldTuning.AMBITION_MAX);
	}

	/**
	 * A new member of the realm's house, named unlike its ruler and living members; an adult also
	 * has an ambition (stage 1 spec b.1).
	 */
	public static Person kin(World w, Realm r, int age, int parent) {
		Person p = heir(w, r.people, age);
		List<String> house = new ArrayList<>(List.of(w.person(r.ruler).name));
		r.kin.forEach(k -> house.add(w.person(k).name));
		p.name = Names.unlike(w, p.name, r.people, false, house);
		p.house = r.house;
		p.parent = parent;
		if (age >= WorldTuning.ADULT_AGE) {
			p.ambition = ambition(w.dice, p);
		}
		r.kin.add(p.id);
		return p;
	}

	/** The person founds a house of their people, named as a person is. */
	public static void foundHouse(World w, Person p) {
		p.house = w.houses.size();
		w.houses.add(new House(p.house, "House " + Names.person(w, p.people), p.people, w.now()));
	}

	/**
	 * The leader of a horde, company or revolt with the given mil. The spec gives no age; a
	 * general's is used.
	 */
	public static Person leader(World w, int people, int mil) {
		int age = WorldTuning.GENERAL_BASE_AGE + w.dice.d(WorldTuning.GENERAL_AGE_DIE);
		Person p = rolled(w, people, age, mil);
		p.name = Names.person(w, people);
		return p;
	}

	private static Person rolled(World w, int people, int age, int mil) {
		Person p = w.newPerson(people, age);
		p.mil = mil;
		p.dip = stat(w.dice);
		p.adm = stat(w.dice);
		temper(w, p);
		return p;
	}

	private static void temper(World w, Person p) {
		p.temper.addAll(temper(w.dice, w.ways[p.people]));
	}

	/**
	 * Three of the eight pairs by the dice; in each, the first side at even odds, tilted 0.2 toward
	 * a trait the people honours and away from one it scorns (design stage 9, 5.1).
	 */
	public static EnumSet<Trait> temper(Dice dice, Ways ways) {
		List<Integer> pairs = new ArrayList<>(IntStream.range(0, Trait.values().length / 2).boxed().toList());
		EnumSet<Trait> out = EnumSet.noneOf(Trait.class);
		for (int i = 0; i < WorldTuning.TEMPER_PAIRS; i++) {
			int pair = pairs.remove(dice.d(pairs.size()) - 1);
			Trait first = Trait.values()[2 * pair];
			Trait second = Trait.values()[2 * pair + 1];
			double odds = WorldTuning.EVEN_ODDS + tilt(ways, first) - tilt(ways, second);
			out.add(dice.chance(odds) ? first : second);
		}
		return out;
	}

	private static double tilt(Ways ways, Trait t) {
		long honoured = ways.honours().stream().filter(v -> leaning(v) == t).count();
		long scorned = ways.scorns().stream().filter(v -> leaning(v) == t).count();
		return WorldTuning.TILT * (honoured - scorned);
	}

	private static Trait leaning(Value v) {
		return WorldTuning.LEANING[v.ordinal()];
	}

	/**
	 * The temper of the realm's ruler; a realm with no ruler or in regency has none (stage 9, 5.2).
	 */
	public static Set<Trait> temper(World w, Realm r) {
		Person ruler = w.person(r.ruler);
		return ruler == null || r.regency ? EnumSet.noneOf(Trait.class) : ruler.temper;
	}

	/** The index into a "by side" table: 0 holds the trait, 1 the other of its pair, 2 neither. */
	public static int side(Set<Trait> temper, Trait t) {
		return temper.contains(t) ? 0 : temper.contains(Trait.values()[t.ordinal() ^ 1]) ? 1 : 2;
	}

	/** The side of the realm's ruler. */
	public static int side(World w, Realm r, Trait t) {
		return side(temper(w, r), t);
	}

	/** The zealot roll at crowning, doubled for the devout. */
	private static boolean zealot(World w, Person p) {
		return w.dice.chance(WorldTuning.ZEALOT_CHANCE * WorldTuning.ZEALOT_TEMPER[side(p.temper, Trait.DEVOUT)]);
	}

	/**
	 * Makes a person who was not created as a ruler the ruler of a KINGDOM or CITY: rolls the
	 * zealot flag.
	 */
	public static void crown(World w, Realm r, Person p) {
		p.zealot = zealot(w, p);
		Changes.ruler(w, r, p);
	}
}
