package lore.strategic.economy;

import lore.strategic.kernel.Relations;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Good;
import lore.strategic.model.Province;
import lore.strategic.model.World;

/** Prices of goods (spec 5.1). */
public final class Prices {
	private Prices() {
	}

	/** Recomputes every good's price ratio; at month 0 it also stores the baselines. */
	public static void update(World w) {
		double[] supply = new double[Good.COUNT];
		double totalProsperity = 0;
		for (Province p : w.provinces) {
			totalProsperity += p.prosperity;
			supply[p.good.ordinal()] += supply(w, p);
		}
		for (Good g : Good.values()) {
			int i = g.ordinal();
			double scarcity = g.demandShare() * totalProsperity / Math.max(supply[i], EconomyTuning.MIN_SUPPLY);
			if (w.month == 0) {
				w.baseline[i] = scarcity;
			}
			double ratio = w.baseline[i] > 0 ? scarcity / w.baseline[i] : 1.0;
			w.priceRatio[i] = Math.clamp(ratio, EconomyTuning.PRICE_MIN, EconomyTuning.PRICE_MAX);
		}
	}

	private static double supply(World w, Province p) {
		double s = p.prosperity * (1 - p.devastation / WorldTuning.PERCENT);
		if (p.owner != World.NONE && Relations.inWar(w, p.owner)) {
			s *= EconomyTuning.WAR_SUPPLY_FACTOR;
		}
		if (p.good == Good.GRAIN && p.harvestFailed(w.month)) {
			s *= WorldTuning.FAILED_HARVEST_FACTOR;
		}
		return s;
	}
}
