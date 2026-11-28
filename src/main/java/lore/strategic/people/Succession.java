package lore.strategic.people;

import java.util.ArrayList;
import lore.strategic.kernel.Borders;
import lore.strategic.kernel.Effects;
import lore.strategic.kernel.KillPerson;
import lore.strategic.kernel.Opinion;
import lore.strategic.kernel.Persons;
import lore.strategic.kernel.SetRuler;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** People in power (spec 11.1): ageing, death, births, new generals and succession. */
public final class Succession {
	private Succession() {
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
					Effects.apply(w, new KillPerson(r.id, leader.id));
				}
			}
			case REBELS -> {
				// A rebel leader is no ruler, heir or general; the yearly roll passes him by.
			}
			}
		}
	}

	/** The yearly chance of death at an age: under 40, 40-59, 60-69, 70 and over. */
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
	 * A KINGDOM's or CITY's year. Dice: deaths of ruler, heir, generals; heir's birth; new general;
	 * succession.
	 */
	private static void court(World w, Realm r) {
		Person ruler = w.person(r.ruler);
		boolean rulerDies = dies(w, ruler);
		Person heir = w.person(r.heir);
		if (heir != null && dies(w, heir)) {
			heir.alive = false;
			r.heir = World.NONE;
		}
		for (int id : new ArrayList<>(r.generals)) {
			Person general = w.person(id);
			if (dies(w, general)) {
				Effects.apply(w, new KillPerson(r.id, general.id));
			}
		}
		int age = ruler.age(w.month);
		boolean fertile = !rulerDies && age >= PeopleTuning.HEIR_MIN_PARENT_AGE
				&& age <= PeopleTuning.HEIR_MAX_PARENT_AGE;
		if (r.heir == World.NONE && fertile && w.dice.chance(PeopleTuning.HEIR_BIRTH_CHANCE)) {
			r.heir = Persons.heir(w, r.people, 0).id;
		}
		if (r.kind == RealmKind.KINGDOM && r.generals.size() < PeopleTuning.MAX_GENERALS
				&& w.dice.chance(PeopleTuning.NEW_GENERAL_CHANCE)) {
			r.generals.add(Persons.general(w, r.people).id);
		}
		if (rulerDies) {
			rulerDied(w, r);
		} else {
			r.regency = age < WorldTuning.ADULT_AGE;
		}
	}

	/**
	 * The ruler dies: an adult heir succeeds, a child heir succeeds under a regency, or the throne
	 * is disputed.
	 */
	public static void rulerDied(World w, Realm r) {
		Person old = w.person(r.ruler);
		old.alive = false;
		int age = old.age(w.now());
		Person heir = w.person(r.heir);
		if (heir == null) {
			disputed(w, r, old, age);
			return;
		}
		r.heir = World.NONE;
		Persons.crown(w, r, heir);
		int heirAge = heir.age(w.now());
		if (heirAge >= WorldTuning.ADULT_AGE) {
			w.log(new Event.Succession(w.now(), old.id, r.id, age, heir.id));
		} else {
			r.addStability(-PeopleTuning.REGENCY_STABILITY_LOSS);
			w.log(new Event.Regency(w.now(), old.id, r.id, age, heir.id, heirAge));
		}
	}

	/**
	 * No heir: a new ruler aged 20 + d20, stability -2, and THRONE claims for friendly kin kingdoms
	 * next door.
	 */
	private static void disputed(World w, Realm r, Person old, int age) {
		int newAge = WorldTuning.NEW_RULER_BASE_AGE + w.dice.d(WorldTuning.NEW_RULER_AGE_DIE);
		Person next = Persons.ruler(w, r.people, newAge);
		Effects.apply(w, new SetRuler(r.id, next.id));
		r.addStability(-PeopleTuning.DISPUTED_STABILITY_LOSS);
		w.log(new Event.Disputed(w.now(), old.id, r.id, age, next.id));
		for (Realm k : w.landed()) {
			if (k.kind == RealmKind.KINGDOM && k.id != r.id && k.people == r.people && Borders.adjacent(w, k.id, r.id)
					&& !k.underTruce(r.id, w.month) && Opinion.of(w, k.id, r.id) >= PeopleTuning.THRONE_MIN_OPINION) {
				k.throneClaims.put(r.id, w.now() + PeopleTuning.THRONE_CLAIM_MONTHS);
			}
		}
	}
}
