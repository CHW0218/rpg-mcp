package lore.strategic.people;

import lore.strategic.model.Law;

/**
 * The numbers of the people module, grouped by section of SPEC-STRATEGIC.md as revised by its
 * sections 16 and 17 and by stage 1 step (b); the parts of one rule share a line.
 */
public final class PeopleTuning {
	private PeopleTuning() {
	}

	// 2. The world. Terrain order: PLAINS, HILLS, FOREST, MARSH, MOUNTAINS.
	public static final int MAX_GENERALS = 2;

	// b.2 Births and deaths
	public static final int[] DEATH_AGES = {16, 40, 60, 70};
	public static final double[] DEATH_CHANCES = {0.02, 0.005, 0.02, 0.06, 0.18};
	public static final int BIRTH_MIN_AGE = 18, BIRTH_MAX_AGE = 50, MAX_CHILDREN = 5;
	public static final double BIRTH_CHANCE = 0.25, NEW_GENERAL_CHANCE = 0.5;

	// b.3 Laws of succession, b.9 item 5 throne claims
	public static final Law[] LAW = {Law.SINGLE_HEIR, Law.ELECTIVE, Law.SINGLE_HEIR, Law.ELECTIVE, Law.NONE}; // by people
	public static final int ELECTION_DIE = 6, MAX_CADETS = 2;
	public static final int THRONE_CLAIM_MONTHS = 60;

	// b.4 Legitimacy: at accession, each year, the latch
	public static final double CARRIED_SHARE = 0.25, YOUNG_RULER_PENALTY = 15;
	public static final int CHILD_BASE = 45, CADET_BASE = 35, CHOSEN_BASE = 35;
	public static final int USURPER_KIN_BASE = 40, USURPER_BASE = 30, FOUNDER_BASE = 20, FIRST_BASE = 50;
	public static final double TARGET_BASE = 50, PER_YEAR = 3, CHILD_BONUS = 10, PER_ADULT = 2, PER_WAR = 10;
	public static final int MAX_YEARS = 10, MAX_ADULTS = 3, MAX_WARS = 2;
	public static final double REGENCY_PENALTY = 15, WEARY_PENALTY = 10, WEARY_EXHAUSTION = 8;
	public static final double LEGITIMACY_MAX = 100, LEGITIMACY_STEPS = 8;
	public static final double UNEASE_ARM = 40, UNEASE_DISARM = 60;

	// b.5 to b.8 Pretenders, civil war and coup
	public static final int RESTLESS_MARSHAL = 2, CRISIS_MONTHS = 120;
	public static final double ROLL_ADULT_CHILD = 0.03, ROLL_YOUNG_CHILD = 0.06, ROLL_CADET = 0.08;
	public static final double ROLL_NEW_HOUSE = 0.20, ROLL_CHOSEN_CHILD = 0.14, ROLL_CHOSEN_OTHER = 0.22;
	public static final double UNEASE_CHANCE = 0.01;
	public static final int CIVIL_WAR_PROVINCES = 3;
	public static final double SHARE_BASE = 0.50, SHARE_PER_WEIGHT = 0.025, SHARE_PER_LEGITIMACY = 0.005,
			SHARE_EVEN_LEGITIMACY = 55, SHARE_MIN = 0.25, SHARE_MAX = 0.65;
	public static final double PRETENDER_WINS_SHARE = 0.6;
	public static final int PARTITION_MONTHS = 60, PARTITION_TRUCE_MONTHS = 120;
	public static final double USURPED_DEATH = 0.5, FALLEN_PRETENDER_DEATH = 0.6, VICTORY_LEGITIMACY = 15;
	public static final double COUP_SUCCESS = 0.5, COUP_RULER_DEATH = 0.5;

	// c.2 The yearly ranking and c.4 the edge; "by step" arrays are indexed by step, 0 unused
	public static final double STRENGTH_LEGITIMACY_DIVISOR = 20, STRENGTH_THREAT = 5;
	public static final double STRENGTH_BORDER = 3, BURDEN_PER_GAIN = 4, BURDEN_AGE_DIVISOR = 15;
	public static final int GAINED_MONTHS = 120, PEAK_PROVINCES = 8;
	public static final int RANK_MIN_REALMS = 3, RANK_PARTS = 3, RANK_TOKEN = 1;
	public static final double TOKEN_CHANCE = 0.35;
	public static final double[] EDGE_CHANCE = {0, 0.08, 0.03, 0, 0, 0}; // by step
	public static final int EDGE_DISTANCE = 2, FALL_CRISIS_MONTHS = 240, FREE_TOWN_TREASURY = 0;

	// c.3 What the step does
	public static final double LEGITIMACY_PER_STEP = 5;
	public static final double[] PRETENDER_FACTOR = {0, 2, 1.5, 1, 1, 1}; // by step
}
