package lore.strategic.provinces;

import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Yearly decay of forts that guard nothing (spec 17.10). */
final class FortDecay {
	private FortDecay() {
	}

	/**
	 * A fort in a province of a KINGDOM or CITY that is not its capital and not on a threatened
	 * border loses 1 level with chance 0.1.
	 */
	static void yearly(World w) {
		for (Province p : w.provinces) {
			Realm owner = w.realm(p.owner);
			if (p.fort >= 1 && owner != null && owner.kind.landed() && p.id != owner.capital
					&& !Domestic.threatened(w, owner, p) && w.dice.chance(ProvincesTuning.FORT_DECAY_CHANCE)) {
				p.fort--;
			}
		}
	}
}
