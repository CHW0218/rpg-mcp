package lore.strategic.provinces;

import lore.strategic.kernel.Relaxation;
import lore.strategic.model.Army;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import lore.strategic.shared.Relations;

/**
 * Devastation (spec 17.2): looting by hostile armies, and the monthly drift toward a resting level.
 */
public final class Devastation {
	private Devastation() {
	}

	public static void monthly(World w) {
		for (Province p : w.provinces) {
			boolean occupied = loot(w, p) || p.siege != null;
			if (occupied) {
				// Stage 1 spec b.9 item 4: slow recovery under occupation.
				p.devastation -= p.devastation / ProvincesTuning.OCCUPIED_RECOVERY_MONTHS;
			}
			boolean quiet = !occupied && drift(w, p);
			p.monthsAtPeace = quiet ? p.monthsAtPeace + 1 : 0;
		}
	}

	/**
	 * A hostile army loots in the first month after it arrives and every 6th month it remains:
	 * devastation += 10 x (1 - devastation/100), or 20 for a horde army. Returns true if any
	 * hostile army is present.
	 */
	private static boolean loot(World w, Province p) {
		boolean present = false;
		for (Army a : w.armiesAt(p.id)) {
			if (!Relations.hostile(w, a, p.owner) && !Relations.hostile(w, a, p.controller)) {
				continue;
			}
			present = true;
			if (Math.floorMod(w.now() - a.arrival - 1, ProvincesTuning.LOOT_INTERVAL) == 0) {
				p.damage(w.realm(a.realm).kind == RealmKind.HORDE ? ProvincesTuning.HORDE_LOOT : ProvincesTuning.LOOT);
			}
		}
		return present;
	}

	/**
	 * With no hostile army and no siege: horde land moves toward 80, unowned land toward 60, and
	 * other land recovers by 1/36 a month, or 1/18 with a fort. Returns true for the last case
	 * (owned and quiet).
	 */
	private static boolean drift(World w, Province p) {
		Realm owner = w.realm(p.owner);
		if (owner == null) {
			p.devastation = Relaxation.step(p.devastation, ProvincesTuning.WILD_LAND_DEVASTATION,
					ProvincesTuning.WILD_LAND_MONTHS);
			return false;
		}
		if (owner.kind == RealmKind.HORDE) {
			p.devastation = Relaxation.step(p.devastation, ProvincesTuning.HORDE_LAND_DEVASTATION,
					ProvincesTuning.HORDE_LAND_MONTHS);
			return false;
		}
		p.devastation -= p.devastation
				/ (p.fort >= 1 ? ProvincesTuning.FORT_RECOVERY_MONTHS : ProvincesTuning.RECOVERY_MONTHS);
		return true;
	}
}
