package lore.strategic.model;

/** The seasons (code design stage 10, section 4): winter is months 12, 1 and 2. */
public enum Season {
	WINTER, SPRING, SUMMER, AUTUMN;

	/** The season of a month of the year, 1 to 12. */
	public static Season of(int monthOfYear) {
		return values()[monthOfYear % WorldTuning.MONTHS_PER_YEAR / WorldTuning.MONTHS_PER_SEASON];
	}
}
