package lore.strategic.provinces;

import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.World;

/** Yearly growth and decline of prosperity (spec 17.11). */
final class ProsperityChange {
	private ProsperityChange() {
	}

	/**
	 * For an owned province: growth with chance 0.15 x (1 - prosperity/cap) if devastation is below
	 * 15 and it has been at peace for 36 months; decline with chance devastation/400.
	 */
	static void yearly(World w) {
		for (Province p : w.provinces) {
			if (p.owner == World.NONE) {
				continue;
			}
			int cap = p.terrain.cap();
			boolean thriving = p.devastation < ProvincesTuning.GROWTH_MAX_DEVASTATION
					&& p.monthsAtPeace >= ProvincesTuning.GROWTH_PEACE_MONTHS && p.prosperity < cap;
			if (thriving && w.dice.chance(ProvincesTuning.GROWTH_CHANCE * (1 - (double) p.prosperity / cap))) {
				p.addProsperity(1);
			}
			if (p.devastation > 0 && p.prosperity > WorldTuning.PROSPERITY_MIN
					&& w.dice.chance(p.devastation / ProvincesTuning.DECLINE_DIVISOR)) {
				p.addProsperity(-1);
				w.log(new Event.Declined(w.now(), p.id));
			}
		}
	}
}
