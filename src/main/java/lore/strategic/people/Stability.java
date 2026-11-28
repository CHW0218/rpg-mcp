package lore.strategic.people;

import lore.strategic.kernel.Realms;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Yearly stability (spec 17.4): it moves toward a target that falls as the realm grows. */
public final class Stability {
	private Stability() {
	}

	/** With chance 0.5, each KINGDOM's and CITY's stability moves 1 toward its target. */
	static void yearly(World w) {
		for (Realm r : w.landed()) {
			int target = target(w, r);
			if (r.stability != target && w.dice.chance(PeopleTuning.STABILITY_MOVE_CHANCE)) {
				r.addStability(r.stability < target ? WorldTuning.STABILITY_STEP : -WorldTuning.STABILITY_STEP);
			}
		}
	}

	/**
	 * 1 + (1 if the ruler is at least 16 and has an heir) + (1 if adm >= 4) - floor(max(0,
	 * provinces - 4) / 3) - (1 if regency) - (1 if exhaustion >= 8) - (1 if bankrupt in the last 10
	 * years), clamped to -3..+3.
	 */
	public static int target(World w, Realm r) {
		Person ruler = w.person(r.ruler);
		int target = PeopleTuning.STABILITY_BASE;
		if (ruler != null && ruler.age(w.now()) >= WorldTuning.ADULT_AGE && r.heir != World.NONE) {
			target++;
		}
		if (ruler != null && ruler.adm >= PeopleTuning.STABILITY_MIN_ADM) {
			target++;
		}
		int extra = Math.max(0, Realms.owned(w, r.id).size() - PeopleTuning.STABILITY_FREE_PROVINCES);
		target -= extra / PeopleTuning.STABILITY_PROVINCES_PER_STEP;
		if (r.regency) {
			target--;
		}
		if (r.exhaustion >= PeopleTuning.STABILITY_WEARY_EXHAUSTION) {
			target--;
		}
		if (w.now() - r.lastBankruptMonth <= PeopleTuning.STABILITY_BANKRUPT_MONTHS) {
			target--;
		}
		return Math.clamp(target, WorldTuning.STABILITY_MIN, WorldTuning.STABILITY_MAX);
	}
}
