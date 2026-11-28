package lore.strategic.provinces;

import java.util.TreeMap;
import lore.strategic.kernel.Relaxation;
import lore.strategic.model.Army;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Reach;
import lore.strategic.shared.Relations;

/**
 * Unrest and the chance of a rising (spec 17.3). Unrest moves a twelfth of the way to a target each
 * month, only in a province a KINGDOM or CITY both owns and controls; an occupied province keeps
 * the unrest it has.
 */
public final class Unrest {
	private Unrest() {
	}

	public static void monthly(World w) {
		TreeMap<Integer, int[]> distances = new TreeMap<>();
		for (Province p : w.provinces) {
			p.aftermath = Math.max(0, p.aftermath - WorldTuning.AFTERMATH / ProvincesTuning.AFTERMATH_MONTHS);
			Realm owner = w.realm(p.owner);
			if (owner == null || !owner.kind.landed()) {
				p.unrest = 0;
				continue;
			}
			if (p.occupied()) {
				continue;
			}
			int dist = distances.computeIfAbsent(owner.id, id -> Reach.distances(w, owner))[p.id];
			p.unrest = Relaxation.step(p.unrest, target(w, p, owner, dist), ProvincesTuning.UNREST_MONTHS);
			double chance = risingChance(p.unrest);
			if (chance > 0 && !Revolts.inTheField(w, p) && w.dice.chance(chance)) {
				p.unrest = 0;
				Revolts.rise(w, p, owner);
			}
		}
	}

	/** The monthly chance of a rising: 0.02 x (unrest/100) squared. */
	public static double risingChance(double unrest) {
		double share = unrest / WorldTuning.UNREST_MAX;
		return ProvincesTuning.RISING_CHANCE * share * share;
	}

	/** clamp(20 x pressure, 0, 100). */
	public static double target(World w, Province p, Realm owner, int dist) {
		return Math.clamp(ProvincesTuning.UNREST_TARGET_FACTOR * pressure(w, p, owner, dist), 0,
				WorldTuning.UNREST_MAX);
	}

	/**
	 * devastation/20 + oppressed/20 + 0.5 x dist + exhaustion/4 - 2 x (step - 3) - 2 - aftermath -
	 * 3 if a friendly army of at least 1000 is present; + 1 under a grasping ruler, - 1 under an
	 * open-handed one (design stage 9, 5.2).
	 */
	public static double pressure(World w, Province p, Realm owner, int dist) {
		double pressure = p.devastation / ProvincesTuning.UNREST_DEVASTATION_DIVISOR
				+ oppressedShare(p, owner) / ProvincesTuning.UNREST_OPPRESSED_DIVISOR
				+ ProvincesTuning.UNREST_DISTANCE_FACTOR * dist
				+ owner.exhaustion / ProvincesTuning.UNREST_EXHAUSTION_DIVISOR
				- ProvincesTuning.UNREST_STEP_FACTOR * (owner.step - ProvincesTuning.UNREST_NEUTRAL_STEP)
				+ ProvincesTuning.UNREST_BASE - p.aftermath
				+ ProvincesTuning.UNREST_TEMPER[Persons.side(w, owner, Trait.GRASPING)];
		return garrisoned(w, p, owner) ? pressure - ProvincesTuning.UNREST_GARRISON : pressure;
	}

	/** The sum of the shares of the peoples the owner oppresses. */
	public static int oppressedShare(Province p, Realm owner) {
		int sum = 0;
		for (int people = 0; people < WorldTuning.PEOPLES; people++) {
			if (owner.oppresses(people)) {
				sum += p.peoples[people];
			}
		}
		return sum;
	}

	/** An army of at least 1000 that acts for the owner or one of its allies. */
	private static boolean garrisoned(World w, Province p, Realm owner) {
		for (Army a : w.armiesAt(p.id)) {
			int acting = Relations.acting(w, a);
			if (a.size >= ProvincesTuning.GARRISON_SIZE && (acting == owner.id || owner.alliances.contains(acting))) {
				return true;
			}
		}
		return false;
	}
}
