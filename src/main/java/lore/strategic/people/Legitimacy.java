package lore.strategic.people;

import lore.strategic.kernel.Latch;
import lore.strategic.kernel.Relaxation;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Realms;

/** A ruler's legitimacy (stage 1 spec b.4). */
public final class Legitimacy {
	private Legitimacy() {
	}

	/** How the crown was reached, with the base of the b.4 table. */
	public enum How {
		CHILD(PeopleTuning.CHILD_BASE),
		CADET(PeopleTuning.CADET_BASE),
		CHOSEN(PeopleTuning.CHOSEN_BASE),
		USURPER_KIN(PeopleTuning.USURPER_KIN_BASE),
		USURPER(PeopleTuning.USURPER_BASE),
		FOUNDER(PeopleTuning.FOUNDER_BASE),
		FIRST(PeopleTuning.FIRST_BASE);

		final int base;

		How(int base) {
			this.base = base;
		}
	}

	/** 0.25 x the previous ruler's (none for FIRST) + the base, -15 if under 16. */
	public static void atAccession(World w, Realm r, How how) {
		double carried = how == How.FIRST ? 0 : PeopleTuning.CARRIED_SHARE * r.legitimacy;
		boolean young = w.person(r.ruler).age(w.now()) < WorldTuning.ADULT_AGE;
		r.legitimacy = carried + how.base - (young ? PeopleTuning.YOUNG_RULER_PENALTY : 0);
	}

	/**
	 * One yearly step toward the target of b.4, which gains 5 x (step - 3) (stage 1 spec c.3), - 5
	 * under a grasping ruler and + 5 under an open-handed one (design stage 9, 5.2).
	 */
	public static void yearly(World w, Realm r) {
		int years = (w.now() - r.reignStart) / WorldTuning.MONTHS_PER_YEAR;
		long adults = r.kin.stream().filter(id -> w.person(id).age(w.now()) >= WorldTuning.ADULT_AGE).count();
		boolean child = r.kin.stream().anyMatch(id -> w.person(id).parent == r.ruler);
		double target = PeopleTuning.TARGET_BASE + PeopleTuning.PER_YEAR * Math.min(years, PeopleTuning.MAX_YEARS)
				+ (child ? PeopleTuning.CHILD_BONUS : 0)
				+ PeopleTuning.PER_ADULT * Math.min(adults, PeopleTuning.MAX_ADULTS)
				+ PeopleTuning.PER_WAR
						* (Math.min(r.warsWon, PeopleTuning.MAX_WARS) - Math.min(r.warsLost, PeopleTuning.MAX_WARS))
				- (r.regency ? PeopleTuning.REGENCY_PENALTY : 0)
				- (r.exhaustion >= PeopleTuning.WEARY_EXHAUSTION ? PeopleTuning.WEARY_PENALTY : 0)
				+ PeopleTuning.LEGITIMACY_PER_STEP * (r.step - WorldTuning.MIDDLE_STEP)
				+ PeopleTuning.LEGITIMACY_TEMPER[Persons.side(w, r, Trait.GRASPING)];
		r.legitimacy = Relaxation.step(r.legitimacy, Math.clamp(target, 0, PeopleTuning.LEGITIMACY_MAX),
				PeopleTuning.LEGITIMACY_STEPS);
	}

	/** Whether the realm is uneasy: armed below 40, disarmed at 60 or above. */
	public static boolean uneasy(Realm r) {
		if (r.components.get(Realms.UNEASE) == null) {
			r.components.set(Realms.UNEASE, new Latch(PeopleTuning.UNEASE_ARM, PeopleTuning.UNEASE_DISARM));
		}
		return r.components.get(Realms.UNEASE).update(r.legitimacy);
	}
}
