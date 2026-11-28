package lore.strategic.shared;

import lore.strategic.model.WorldTuning;

/** The size edge in a battle (spec 8.2). */
public final class BattleMath {
	private BattleMath() {
	}

	/** clamp(round(3 x log2(attacker size / defender size)), -9, 9). */
	public static int edge(int attackerSize, int defenderSize) {
		double ratio = (double) Math.max(attackerSize, 1) / Math.max(defenderSize, 1);
		return Math.clamp(Math.round(WorldTuning.EDGE_FACTOR * log2(ratio)), -WorldTuning.EDGE_MAX,
				WorldTuning.EDGE_MAX);
	}

	private static double log2(double x) {
		return Math.log(x) / Math.log(2);
	}
}
