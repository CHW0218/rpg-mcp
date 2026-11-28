package lore.strategic.model;

import lore.strategic.kernel.WorldTuning;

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

	/** Mountains and marsh are wild land and never a homeland (spec 3 steps 5 and 6). */
	public boolean rough() {
		return this == MOUNTAINS || this == MARSH;
	}
}
