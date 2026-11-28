package lore.ground;

/** The ground view's numbers (code design stage 2, section 2). */
public final class GroundTuning {
	/**
	 * From a town to its fort; to any other place, the base plus one step per level of the
	 * province's terrain difficulty (code design stage 4b, section 1).
	 */
	public static final int FORT_MINUTES = 30, PATH_MINUTES = 120, PATH_MINUTES_PER_LEVEL = 60;

	private GroundTuning() {
	}
}
