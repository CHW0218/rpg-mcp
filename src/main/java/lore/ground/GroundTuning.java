package lore.ground;

import java.util.EnumSet;
import java.util.Set;
import lore.strategic.model.Terrain;

/** The ground view's numbers (code design stage 2, section 2). */
public final class GroundTuning {
	/**
	 * Route days: the base, plus ROUGH_DAYS if either end is rough, plus MOUNTAIN_DAYS if either is
	 * mountains.
	 */
	public static final int ROUTE_DAYS = 2, ROUGH_DAYS = 1, MOUNTAIN_DAYS = 2;
	public static final Set<Terrain> ROUGH = EnumSet.of(Terrain.HILLS, Terrain.FOREST, Terrain.MARSH);
	/**
	 * From a town to its fort; to any other place, the base plus one step per level of the
	 * province's terrain difficulty (code design stage 4b, section 1).
	 */
	public static final int FORT_MINUTES = 30, PATH_MINUTES = 120, PATH_MINUTES_PER_LEVEL = 60;

	private GroundTuning() {
	}
}
