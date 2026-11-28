package lore.strategic.war;

import lore.strategic.kernel.WorldTuning;

/** The siege formulas (spec 8.3, 16 items 4 and 8). */
public final class Siege {
	private Siege() {
	}

	/** The size a side needs to besiege: 250 x (1 + 3 x fort). */
	public static int sizeNeeded(int fort) {
		return WarTuning.SIEGE_BASE_SIZE * (1 + WarTuning.SIEGE_SIZE_PER_FORT * fort);
	}

	/**
	 * Months required: 2 + 4 x fort, halved (rounded up) when retaking a province in the besieger's
	 * cores.
	 */
	public static int monthsRequired(int fort, boolean core) {
		int months = WarTuning.SIEGE_BASE_MONTHS + WarTuning.SIEGE_MONTHS_PER_FORT * fort;
		return core ? Math.ceilDiv(months, WorldTuning.HALF) : months;
	}

	/** Months rebels need to take the province they rose in: 6 + 6 x fort. */
	public static int rebelMonthsRequired(int fort) {
		return WarTuning.REBEL_SIEGE_BASE_MONTHS + WarTuning.REBEL_SIEGE_MONTHS_PER_FORT * fort;
	}
}
