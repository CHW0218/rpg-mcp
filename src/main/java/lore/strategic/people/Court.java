package lore.strategic.people;

import java.util.ArrayList;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Persons;

/** The yearly step of the people in power (stage 1 spec b.2): deaths, births, generals. */
public final class Court {
	private Court() {
	}

	public static void yearly(World w) {
		for (Realm r : w.living()) {
			if (!r.alive) {
				continue;
			}
			switch (r.kind) {
			case KINGDOM, CITY -> court(w, r);
			case HORDE, COMPANY -> {
				Person leader = w.person(r.ruler);
				if (leader != null && dies(w, leader)) {
					Changes.kill(w, r, leader);
				}
			}
			case REBELS -> {
				// A rebel leader is no ruler, house member or general; the yearly roll passes him by.
			}
			}
		}
		for (Person p : w.persons) {
			if (p.alive && p.exiledFrom != World.NONE && dies(w, p)) {
				p.alive = false;
			}
		}
	}

	/** The yearly chance of death at an age: under 16, 16-39, 40-59, 60-69, 70 and over. */
	public static double deathChance(int age) {
		int band = 0;
		while (band < PeopleTuning.DEATH_AGES.length && age >= PeopleTuning.DEATH_AGES[band]) {
			band++;
		}
		return PeopleTuning.DEATH_CHANCES[band];
	}

	private static boolean dies(World w, Person p) {
		return w.dice.chance(deathChance(p.age(w.month)));
	}

	/**
	 * A KINGDOM's or CITY's year. Dice: deaths of ruler, kin (and the ambition of kin who come of
	 * age), generals; a birth; a new general; the succession; then legitimacy moves.
	 */
	private static void court(World w, Realm r) {
		Person ruler = w.person(r.ruler);
		boolean rulerDies = dies(w, ruler);
		int children = 0;
		for (int id : new ArrayList<>(r.kin)) {
			Person p = w.person(id);
			if (dies(w, p)) {
				p.alive = false;
				r.kin.remove((Integer) id);
				continue;
			}
			if (p.age(w.month) == WorldTuning.ADULT_AGE) {
				p.ambition = Persons.ambition(w.dice, p);
			}
			children += p.parent == ruler.id ? 1 : 0;
		}
		for (int id : new ArrayList<>(r.generals)) {
			Person general = w.person(id);
			if (dies(w, general)) {
				Changes.kill(w, r, general);
			}
		}
		int age = ruler.age(w.month);
		boolean fertile = !rulerDies && age >= PeopleTuning.BIRTH_MIN_AGE && age <= PeopleTuning.BIRTH_MAX_AGE
				&& children < PeopleTuning.MAX_CHILDREN;
		if (fertile && w.dice.chance(PeopleTuning.BIRTH_CHANCE)) {
			Persons.kin(w, r, 0, ruler.id);
		}
		if (r.kind == RealmKind.KINGDOM && r.generals.size() < PeopleTuning.MAX_GENERALS
				&& w.dice.chance(PeopleTuning.NEW_GENERAL_CHANCE)) {
			r.generals.add(Persons.general(w, r.people).id);
		}
		if (rulerDies) {
			Succession.rulerDied(w, r);
		} else {
			r.regency = age < WorldTuning.ADULT_AGE;
		}
		Legitimacy.yearly(w, r);
	}
}
