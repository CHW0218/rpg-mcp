package lore.strategic.model;

import lore.strategic.kernel.WorldTuning;

/** The two rounding rules (spec 0). */
public final class Rounding {
	private Rounding() {
	}

	/** Rounds down to a multiple of 250. */
	public static int round250(double x) {
		return (int) Math.floor(x / WorldTuning.ROUND_UNIT) * WorldTuning.ROUND_UNIT;
	}

	/** A percent loss: the nearest integer, at least 1. */
	public static int loss(int size, double fraction) {
		return Math.max(WorldTuning.MIN_LOSS, (int) Math.round(size * fraction));
	}
}
