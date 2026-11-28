package lore.strategic.wild;

/**
 * The numbers of the wild module, grouped by section of SPEC-STRATEGIC.md as revised by its
 * sections 16 and 17; the parts of one rule share a line.
 */
public final class WildTuning {
	private WildTuning() {
	}

	// 7.2 KINGDOM and CITY acts
	// A HORDE (7.3) and a COMPANY (9.2, 9.3) take no 7.2 act; their month in the strategy step comes first
	public static final int ACT_HORDE = 0;

	// 7.3 HORDE
	public static final double HORDE_GROWTH = 0.02, HORDE_MAX_GROWTH = 1.5, HORDE_ATTRITION = 0.01;
	// Design D rule 7: a horde that has held land outside the deep wild for ten years settles there
	public static final int HORDE_SETTLE_MONTHS = 36;

	// 10. Lairs and raids
	public static final double LAIR_DEVASTATION = 40, LAIR_CHANCE_DIVISOR = 200;
	public static final int LAIR_DISTANCE = 3;
	public static final int LAIR_TIER_BASE = 1, LAIR_TIER_DIVISOR = 25, LAIR_TIER_MIN = 2, LAIR_TIER_MAX = 4;
	public static final int LAIR_GONE_DEVASTATION = 20;
	public static final double RAID_CHANCE_PER_TIER = 0.1;
	public static final int RAID_DEVASTATION = 10, RAID_UNREST = 10;

	// 11.7 Province events
	public static final int MAX_HORDES = 2, INCURSION_DEVASTATION = 35;
	public static final double INCURSION_CHANCE = 0.01, INCURSION_DIVISOR = 4.0, INCURSION_MAX_CHANCE = 0.1;
	public static final int HORDE_BASE_SIZE = 2000, HORDE_SIZE_STEP = 500, HORDE_SIZE_DIE = 6;
	public static final int HORDE_MIL_DIE = 4, HORDE_MIL_BONUS = 2;

	// 11.9 The Great Incursion
	public static final int CRISIS_HORDES = 3, CRISIS_MIL = 5;
	public static final int CRISIS_BASE_SIZE = 8000, CRISIS_SIZE_STEP = 1000, CRISIS_SIZE_DIE = 6;
}
