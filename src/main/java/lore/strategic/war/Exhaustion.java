package lore.strategic.war;

import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.shared.Relations;

/** Monthly war exhaustion (spec 17.6). */
public final class Exhaustion {
	private Exhaustion() {
	}

	/**
	 * Exhaustion leaks a sixtieth each month; then +0.15 for a realm in a war or with a horde or
	 * rebels on its land, and +0.05 per province it owns that a hostile realm controls.
	 */
	public static void monthly(World w) {
		for (Realm r : w.landed()) {
			double change = -r.exhaustion / WarTuning.EXHAUSTION_DECAY_MONTHS;
			if (Relations.inWar(w, r.id) || !Relations.intruders(w, r, false).isEmpty()) {
				change += WarTuning.WAR_EXHAUSTION;
			}
			for (Province p : w.provinces) {
				if (p.owner == r.id && Relations.hostile(w, r.id, p.controller)) {
					change += WarTuning.OCCUPIED_EXHAUSTION;
				}
			}
			r.addExhaustion(change);
		}
	}
}
