package lore.strategic.model;

/** The state of a REBELS realm (spec 6.2). */
public final class Rebellion {
	/** The province the revolt rose in. */
	public int home = World.NONE;
	/** Consecutive months the rebels have controlled it. */
	public int monthsInControl;
}
