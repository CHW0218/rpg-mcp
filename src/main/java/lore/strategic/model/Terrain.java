package lore.strategic.model;

/** Province terrain with its fixed values (spec 2.2, 3). */
public enum Terrain {
	PLAINS, HILLS, FOREST, MARSH, MOUNTAINS;

	/** The highest prosperity a province of this terrain can reach. */
	public int cap() {
		return WorldTuning.PROSPERITY_CAP[ordinal()];
	}

	public int baseProsperity() {
		return WorldTuning.BASE_PROSPERITY[ordinal()];
	}

	/** The defender's bonus in battle. */
	public int defence() {
		return WorldTuning.DEFENCE_BONUS[ordinal()];
	}

	/** Months an army takes to enter a province of this terrain. */
	public int moveMonths() {
		return WorldTuning.MOVE_MONTHS[ordinal()];
	}

	/**
	 * Road days to a neighbour of terrain {@code b}: the base, plus a day if either is rough, plus
	 * two if either is mountains.
	 */
	public int roadDays(Terrain b) {
		boolean rough = WorldTuning.ROUGH_ROAD[ordinal()] || WorldTuning.ROUGH_ROAD[b.ordinal()];
		return WorldTuning.ROUTE_DAYS + (rough ? WorldTuning.ROUGH_DAYS : 0)
				+ (this == MOUNTAINS || b == MOUNTAINS ? WorldTuning.MOUNTAIN_DAYS : 0);
	}

	/**
	 * In that season: in winter one day more, two where either is mountains (design stage 10, 4).
	 */
	public int roadDays(Terrain b, Season s) {
		return roadDays(b) + (s != Season.WINTER ? 0
				: this == MOUNTAINS || b == MOUNTAINS ? WorldTuning.WINTER_MOUNTAIN_DAYS : WorldTuning.WINTER_DAYS);
	}

	/** Mountains and marsh are wild land and never a homeland (spec 3 steps 5 and 6). */
	public boolean rough() {
		return this == MOUNTAINS || this == MARSH;
	}
}
