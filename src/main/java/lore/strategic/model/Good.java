package lore.strategic.model;

/** Trade goods (spec 2.2, 5.1). */
public enum Good {
	GRAIN, LIVESTOCK, TIMBER, IRON, SALT, CLOTH, WINE, REAGENTS;

	public static final int COUNT = values().length;

	/** This good's share of total demand. */
	public double demandShare() {
		return WorldTuning.DEMAND_SHARE[ordinal()];
	}
}
