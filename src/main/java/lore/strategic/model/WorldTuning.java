package lore.strategic.model;

/**
 * The numbers that world generation, the model, the reports and more than one module use, grouped
 * by section of SPEC-STRATEGIC.md as revised by its sections 16 and 17; the parts of one rule share
 * a line. Arrays marked "by Terrain", "by Good" or "by ModKind" are indexed by that enum's ordinal.
 */
public final class WorldTuning {
	private WorldTuning() {
	}

	// 0. Ground rules
	public static final int ROUND_UNIT = 250;
	public static final int MIN_LOSS = 1;
	public static final int HALF = 2;
	public static final double PERCENT = 100.0;

	// 1. Time
	public static final int MONTHS_PER_YEAR = 12, MONTHS_PER_SEASON = 3;

	// 2. The world. Terrain order: PLAINS, HILLS, FOREST, MARSH, MOUNTAINS.
	public static final int PEOPLES = 5, WILD_PEOPLE = 4, SHARE_TOTAL = 100;
	public static final int[] PROSPERITY_CAP = {10, 8, 7, 5, 5}; // by Terrain
	public static final int[] DEFENCE_BONUS = {0, 1, 1, 1, 2}; // by Terrain
	public static final int[] MOVE_MONTHS = {1, 1, 1, 2, 2}; // by Terrain
	// Road days between neighbours (code design stage 2, section 2): the base, more if either end is rough
	public static final int ROUTE_DAYS = 2, ROUGH_DAYS = 1, MOUNTAIN_DAYS = 2, WINTER_DAYS = 1,
			WINTER_MOUNTAIN_DAYS = 2;
	public static final boolean[] ROUGH_ROAD = {false, true, true, true, false}; // by Terrain
	public static final int PROSPERITY_MIN = 1;
	public static final int DEVASTATION_MAX = 100;
	public static final int UNREST_MAX = 100;
	public static final int FORT_MAX = 3;
	public static final int ADULT_AGE = 16;
	public static final double EXHAUSTION_MAX = 20.0;
	public static final int MAX_ALLIANCES = 2;
	public static final int STAT_DIE = 4, STAT_OFFSET = 2, STAT_MAX = 6;
	public static final double ZEALOT_CHANCE = 0.15;
	public static final int MIN_ARMY = 100;
	public static final int MAX_SITES = 4;

	// 3. World generation
	public static final int GRID_WIDTH = 8, GRID_HEIGHT = 6;
	public static final int SMOOTH_PASSES = 2;
	public static final double MOUNTAIN_ELEVATION = 0.85, HILL_ELEVATION = 0.65;
	public static final double WET_MOISTURE = 0.65, MARSH_ELEVATION = 0.20;
	public static final int[] BASE_PROSPERITY = {5, 4, 3, 2, 2}; // by Terrain
	public static final int PROSPERITY_DIE = 3, PROSPERITY_DIE_OFFSET = 2;
	public static final int[] GOODS_PLAINS = {50, 25, 15, 10}; // grain, livestock, cloth, wine
	public static final int[] GOODS_HILLS = {30, 25, 25, 20}; // livestock, wine, iron, salt
	public static final int[] GOODS_FOREST = {60, 20, 20}; // timber, reagents, livestock
	public static final int[] GOODS_MARSH = {50, 50}; // salt, reagents
	public static final int[] GOODS_MOUNTAINS = {60, 20, 20}; // iron, salt, reagents
	public static final int WILD_FOREST_DISTANCE = 5, WILD_DEVASTATION = 30;
	public static final int MIXED_DISTANCE = 1, MAJOR_SHARE = 75, MINOR_SHARE = 25;
	public static final int PROVINCES_PER_REALM = 5, MIN_REALMS_PER_PEOPLE = 1, MAX_REALMS_PER_PEOPLE = 3;
	public static final int MAX_REALM_PROVINCES = 6, LEFTOVER_DEVASTATION = 10;
	public static final int CITY_PROVINCES = 1, CITY_PROSPERITY_BONUS = 2, CITY_FORT = 2;
	public static final int CAPITAL_FORT = 2, BORDER_FORT = 1;
	public static final double BORDER_FORT_CHANCE = 0.4;
	public static final int RULER_BASE_AGE = 25, RULER_AGE_DIE = 25;
	// Stage 1 spec b.1, b.4: the house at world generation, and ambition
	public static final double CHILD_CHANCE = 0.6, CADET_CHANCE = 0.5;
	public static final int CHILD_AGE_DIE = 20, CHILD_AGE_OFFSET = 1, CADET_BASE_AGE = 20, CADET_AGE_DIE = 20;
	public static final int START_LEGITIMACY = 50, START_LEGITIMACY_DIE = 20;
	public static final int AMBITION_DIE = 4, AMBITION_OFFSET = 1, AMBITION_MAX = 3;
	public static final Law[] LAW = {Law.SINGLE_HEIR, Law.ELECTIVE, Law.SINGLE_HEIR, Law.ELECTIVE, Law.NONE}; // by people
	// Design stage 9, 5.1: ways and temper. "By side" arrays: the first trait named, its pair, neither.
	public static final Value[] LAW_HONOURS = {Value.LINEAGE, Value.OATHS, Value.FREEDOM}; // by Law
	public static final int HONOURED = 3, SCORNED = 2, TEMPER_PAIRS = 3;
	public static final double EVEN_ODDS = 0.5, TILT = 0.2;
	public static final Trait[] LEANING = {Trait.SUSPICIOUS, Trait.TRUSTING, Trait.GRASPING, Trait.BOLD, Trait.DEVOUT,
			Trait.CONTENT, Trait.OPEN_HANDED, Trait.PLAIN, Trait.RESTLESS, Trait.PROUD, Trait.GUARDED, Trait.PATIENT}; // by Value
	// 5.2: what a ruler's temper decides, where shared code decides it
	public static final double[] INCOME_TEMPER = {1.1, 0.92, 1}; // by side: GRASPING
	public static final double[] GRUDGE_TEMPER = {1.5, 0.7, 1}; // by side: WRATHFUL
	public static final double[] ZEALOT_TEMPER = {2, 1, 1}; // by side: DEVOUT
	public static final int[] AMBITION_TEMPER = {1, -1, 0}; // by side: RESTLESS
	public static final int GENERAL_MIL_DIE = 6, GENERAL_BASE_AGE = 25, GENERAL_AGE_DIE = 15;
	public static final int START_TREASURY_MONTHS = 6;
	public static final double START_MANPOWER_SHARE = 0.6;
	public static final int UNITE_MIN_PROVINCES = 2, UNITE_RANGE = 2;
	public static final double NAME_MID_CHANCE = 0.5;
	public static final int NAME_RETRIES = 5;

	// 5.1 Prices
	public static final double[] DEMAND_SHARE = {0.22, 0.14, 0.12, 0.14, 0.10, 0.12, 0.08, 0.08}; // by Good
	public static final double FAILED_HARVEST_FACTOR = 0.5;

	// 5.2 Realm economy
	public static final double PRICE_INCOME_FACTOR = 0.2, CITY_INCOME_FACTOR = 1.5;
	public static final double REACH_MIN = 0.5, REACH_PER_STEP = 0.06;
	public static final int DETACHED_DISTANCE = 2;
	public static final int MANPOWER_PER_PROSPERITY = 250;

	// Stage 1 spec c.1 The step and the tokens, c.3 max manpower
	public static final int STEP_MIN = 1, STEP_MAX = 5, MIDDLE_STEP = 3, NEW_REALM_STEP = 4, STEP_TOKENS = 5;
	public static final double MANPOWER_STEP_BASE = 0.8, MANPOWER_PER_STEP = 0.1;

	// 17.2 Devastation
	public static final int DEVASTATION_HIGH = 50;

	// 17.3 Unrest and risings
	public static final double AFTERMATH = 5.0;
	public static final int TRUCE_MONTHS = 60;

	// 7. Strategy and 7.1 Opinion
	public static final double MANPOWER_STRENGTH = 0.5, ALLY_STRENGTH = 0.7;
	public static final int OPINION_SAME_PEOPLE = 20, OPINION_OPPRESSED = -30, OPINION_ACCEPTED = 10;
	public static final int OPINION_PER_CORE = -15, OPINION_CORE_FLOOR = -60;
	public static final int OPINION_ALLIED = 40, OPINION_WAR = -100;
	// by ModKind: TOOK_PROVINCE, HELPED_IN_WAR, REFUSED_CALL, AGGRESSION
	public static final double[] MODIFIER_VALUE = {-30, 30, -40, -10};
	public static final double[] MODIFIER_DECAY = {0.25, 0.5, 0.5, 0.2};
	// 17.8 Fear
	public static final int FEAR_RANGE = 3;
	public static final double FEAR_SHARE = 0.15, OPINION_FEAR = -60, AGGRESSION_FLOOR = -50;

	// 7.2 KINGDOM and CITY acts
	// by Cause: RECONQUEST, UNIFY, CLAIM, LIBERATE, SUBJUGATE, THRONE
	public static final int CITY_CROWN_PROVINCES = 4;
	public static final double STANDING_SHARE = 0.25, CITY_STANDING_SHARE = 0.15;
	public static final double RECRUIT_MAX_SHARE = 0.25;
	public static final int MEN_PER_COIN = 250;

	// 8.2 Battle
	public static final int BATTLE_DIE = 10, EDGE_FACTOR = 3, EDGE_MAX = 9;
	public static final int ROUT_MARGIN = 6, WIN_MARGIN = 2;
	public static final double ROUT_WINNER_LOSS = 0.05, ROUT_LOSER_LOSS = 0.40;
	public static final double WIN_WINNER_LOSS = 0.10, WIN_LOSER_LOSS = 0.20, STANDOFF_LOSS = 0.10;
	public static final double LOSER_DEATH = 0.08, ROUTED_DEATH = 0.15, WINNER_DEATH = 0.02, STANDOFF_DEATH = 0.03;
	public static final int WIN_SCORE = 2, ROUT_SCORE = 4;
	public static final double LOSS_EXHAUSTION = 0.5, ROUT_EXHAUSTION = 1.0, STANDOFF_EXHAUSTION = 0.2;
	public static final int NOTABLE_BATTLE_LOSSES = 1000;
	/** A minor event is news only this many road days away (code design stage 8, section 3). */
	public static final int NEAR_NEWS_DAYS = 8;

	// 8.5 Realm death
	public static final int FALLEN_COURT_TIER = 3;

	// 9. Companies
	public static final int COMPANY_MIN_SIZE = 200;
	public static final int CONTRACT_UPKEEP = 10;

	// 11.1 People in power
	public static final int NEW_RULER_BASE_AGE = 20, NEW_RULER_AGE_DIE = 20;
	public static final int NEW_LEADER_MIL_DIE = 4, NEW_LEADER_MIL_BONUS = 1;
	public static final double HORDE_SPLIT_CHANCE = 0.3;

	// 13. Measurement targets, each {low, high}
	public static final int DECADE_YEARS = 10, CENTURY_YEARS = 100, TURNOVER_YEARS = 50;
	public static final double[] TARGET_WARS_PER_DECADE = {2, 6};
	public static final double[] TARGET_TURNOVER = {0.15, 0.40};
	public static final double[] TARGET_DESTROYED_PER_CENTURY = {2, 6};
	public static final double[] TARGET_FOUNDED_PER_CENTURY = {2, 6};
	public static final double[] TARGET_LIVING_REALMS = {6, 16};
	public static final double[] TARGET_LARGEST_SHARE = {0, 0.40};
	public static final double[] TARGET_DEVASTATED_SHARE = {0.05, 0.20};
	public static final double[] TARGET_RULERS_PER_CENTURY = {3, 7};
	public static final double[] TARGET_SITES_PER_PROVINCE = {0.5, 1.5};
	public static final double[] TARGET_UNOWNED_SHARE = {0, 0.25};
	public static final double[] TARGET_RISINGS_PER_CENTURY = {5, 25};
	public static final double[] TARGET_BANKRUPTCIES_PER_CENTURY = {0, 10};
	/** Stage 1 spec b.11 gives its measures no target. */
	public static final double[] NO_TARGET = {0, Double.POSITIVE_INFINITY};
}
