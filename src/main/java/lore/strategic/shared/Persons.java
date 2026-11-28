package lore.strategic.shared;

import lore.strategic.model.Dice;
import lore.strategic.model.House;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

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

	/** A KINGDOM's general: aged 25 + d15, mil d6, then an ambition. */
	public static Person general(World w, int people) {
		Person p = leader(w, people, w.dice.d(WorldTuning.GENERAL_MIL_DIE));
		p.ambition = ambition(w.dice);
		return p;
	}

	/** d4 - 1 (stage 1 spec b.1). */
	public static int ambition(Dice dice) {
		return dice.d(WorldTuning.AMBITION_DIE) - WorldTuning.AMBITION_OFFSET;
	}

	/** A new member of the realm's house; an adult also has an ambition (stage 1 spec b.1). */
	public static Person kin(World w, Realm r, int age, int parent) {
		Person p = heir(w, r.people, age);
		p.house = r.house;
		p.parent = parent;
		if (age >= WorldTuning.ADULT_AGE) {
			p.ambition = ambition(w.dice);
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
		return p;
	}

	/**
	 * Makes a person who was not created as a ruler the ruler of a KINGDOM or CITY: rolls the
	 * zealot flag.
	 */
	public static void crown(World w, Realm r, Person p) {
		p.zealot = w.dice.chance(WorldTuning.ZEALOT_CHANCE);
		Changes.ruler(w, r, p);
	}
}
