package lore.strategic.model;

/** The state of the world at the end of one year, for the per-decade series (spec 17.14). */
public record YearSample(double meanDevastation, double meanUnrest, double meanStability, int livingRealms,
		double largestShare, int wars, int risingsSoFar, long treasury, long income, long armies, long maxManpower) {
}
