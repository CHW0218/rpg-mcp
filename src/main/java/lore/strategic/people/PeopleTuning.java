package lore.strategic.people;

/**
 * The numbers of the people module, grouped by section of SPEC-STRATEGIC.md as revised by its
 * sections 16 and 17; the parts of one rule share a line.
 */
public final class PeopleTuning {
	private PeopleTuning() {
	}

	// 2. The world. Terrain order: PLAINS, HILLS, FOREST, MARSH, MOUNTAINS.
	public static final int MAX_GENERALS = 2;

	// 11.1 People in power
	public static final int[] DEATH_AGES = {40, 60, 70};
	public static final double[] DEATH_CHANCES = {0.005, 0.02, 0.06, 0.18};
	public static final int HEIR_MIN_PARENT_AGE = 18, HEIR_MAX_PARENT_AGE = 55;
	public static final double HEIR_BIRTH_CHANCE = 0.2, NEW_GENERAL_CHANCE = 0.5;
	public static final int REGENCY_STABILITY_LOSS = 1, DISPUTED_STABILITY_LOSS = 2;
	public static final double THRONE_MIN_OPINION = 0;
	public static final int THRONE_CLAIM_MONTHS = 60;

	// 17.4 Stability and 11.3 Policy toward peoples
	public static final int STABILITY_BASE = 1, STABILITY_MIN_ADM = 4;
	public static final int STABILITY_FREE_PROVINCES = 4, STABILITY_PROVINCES_PER_STEP = 3;
	public static final double STABILITY_WEARY_EXHAUSTION = 8.0, STABILITY_MOVE_CHANCE = 0.5;
	public static final int STABILITY_BANKRUPT_MONTHS = 120;
}
