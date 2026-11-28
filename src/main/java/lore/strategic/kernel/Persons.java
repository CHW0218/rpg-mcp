package lore.strategic.kernel;

import lore.strategic.model.Dice;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/**
 * Creating people (spec 2.4). Dice order for every person: age (if rolled), mil, dip, adm, zealot,
 * name.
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
		p.zealot = w.dice.chance(WorldTuning.ZEALOT_CHANCE);
		p.name = Names.person(w, people);
		return p;
	}

	/** An heir of the given age; the zealot roll waits until the heir is crowned. */
	public static Person heir(World w, int people, int age) {
		Person p = rolled(w, people, age, stat(w.dice));
		p.name = Names.person(w, people);
		return p;
	}

	/** A KINGDOM's general: aged 25 + d15, mil d6. */
	public static Person general(World w, int people) {
		return leader(w, people, w.dice.d(WorldTuning.GENERAL_MIL_DIE));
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
		return p;
	}

	/**
	 * Makes a person who was not created as a ruler the ruler of a KINGDOM or CITY: rolls the
	 * zealot flag.
	 */
	public static void crown(World w, Realm r, Person p) {
		p.zealot = w.dice.chance(WorldTuning.ZEALOT_CHANCE);
		enthrone(w, r, p);
	}

	/** Seats a ruler and sets the regency flag from the ruler's age. */
	public static void enthrone(World w, Realm r, Person p) {
		r.ruler = p.id;
		r.regency = p.age(w.now()) < WorldTuning.ADULT_AGE;
		w.stats.rulers++;
	}
}
