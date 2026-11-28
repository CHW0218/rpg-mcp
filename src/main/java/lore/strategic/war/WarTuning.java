package lore.strategic.war;

/**
 * The numbers of the war module, grouped by section of SPEC-STRATEGIC.md as revised by its sections
 * 16 and 17; the parts of one rule share a line.
 */
public final class WarTuning {
	private WarTuning() {
	}

	// 2. The world. Terrain order: PLAINS, HILLS, FOREST, MARSH, MOUNTAINS.
	public static final int BATTLE_SCORE_MAX = 30;
	public static final int SITE_TIER_MIN = 1, SITE_TIER_MAX = 4;

	// 17.3 Unrest and risings
	public static final int REBEL_SIEGE_BASE_MONTHS = 6, REBEL_SIEGE_MONTHS_PER_FORT = 6;

	// 7. Strategy and 7.1 Opinion
	// 17.8 Fear
	public static final int AGGRESSION_RANGE = 3;
	public static final double COALITION_MAX_OPINION = -50, COALITION_CHANCE = 0.5;

	// Stage 1 spec c.2: the tokens of a war's end
	public static final int LOST_WAR_TOKENS = -2, WON_WAR_TOKENS = 1;

	// 7.2 KINGDOM and CITY acts
	public static final int OPENING_PEACE_MONTHS = 24;
	public static final int WAR_RECRUIT_UPKEEP_MONTHS = 3, HIRE_MIN_TREASURY = 100, HIRE_RANGE = 4;
	public static final int WAR_MIN_STEP = 2, WAR_UPKEEP_MONTHS = 3;
	public static final double WAR_MAX_EXHAUSTION = 3.0;
	public static final int SUBJUGATE_PROSPERITY_RATIO = 3;
	public static final double SUBJUGATE_MAX_OPINION = 0;
	public static final double WAR_STRENGTH_RATIO = 1.0, WAR_WEIGHT_MAX_RATIO = 2.0;
	public static final double WAR_CHANCE = 0.01, WAR_CHANCE_MIL_DIVISOR = 3.0;
	// Design stage 10, section 4: by Season, from winter
	public static final double[] WAR_CHANCE_SEASON = {0.25, 1.5, 1, 1};
	// Design stage 9, 5.2: by side of the ruler's temper (the trait named, its pair, neither)
	public static final double[] WAR_CHANCE_TEMPER = {1.5, 0.6, 1}, WAR_RATIO_TEMPER = {0.85, 1.2, 1}; // BOLD
	// Stage 1 spec b.6: opportunism after a succession
	public static final int OPPORTUNITY_MONTHS = 12;
	public static final double OPPORTUNITY_FACTOR = 1.7;
	// by Cause: RECONQUEST, UNIFY, CLAIM, LIBERATE, SUBJUGATE, THRONE
	public static final double[] CAUSE_WEIGHT = {3, 2, 2, 2, 1, 2};
	public static final double DEFENDER_ALLY_MIN_OPINION = 0, ATTACKER_ALLY_MIN_OPINION = 20;
	public static final double WAR_STANDING_SHARE = 1.0;
	// Each act's place in the order of 7.2
	public static final int ACT_AT_WAR = 1, ACT_DECLARE_WAR = 3;

	// 8.1 Orders and movement
	public static final double RETREAT_RATIO = 1.25, RELIEVE_RATIO = 0.9, ATTACK_RATIO = 0.8;
	public static final int ATTACK_RANGE = 2;

	// 8.2 Battle
	public static final int BATTLEFIELD_LOSSES = 2500, GREAT_BATTLEFIELD_LOSSES = 6000;
	public static final int BATTLEFIELD_TIER = 1, GREAT_BATTLEFIELD_TIER = 2;

	// 8.3 Siege
	public static final int SIEGE_BASE_SIZE = 250, SIEGE_SIZE_PER_FORT = 3;
	public static final double SIEGE_ATTRITION = 0.01;
	public static final int SIEGE_BASE_MONTHS = 2, SIEGE_MONTHS_PER_FORT = 4;
	public static final double SACK = 30, HORDE_SACK = 50, SACK_UNREST = 20;
	public static final int SACK_PROSPERITY_LOSS = 1, SACK_PROSPERITY_DEVASTATION = 50;
	public static final int RUIN_DEVASTATION = 50, RUIN_MIN_PROSPERITY = 4, RUIN_TIER_BASE = 1, RUIN_TIER_DIVISOR = 3;

	// 8.4 Peace
	public static final int PEACE_MIN_MONTHS = 6;
	public static final double OCCUPATION_SCALE = 100.0, OCCUPATION_MAX = 70.0, WAR_SCORE_MAX = 100.0;
	public static final double WIN_SCORE_MIN = 20.0, DECISIVE_SCORE = 50.0, WEARY_EXHAUSTION = 8.0;
	public static final int LONG_WAR_MONTHS = 18;
	public static final double[] YIELD_TEMPER = {3, -2, 0}; // by side: PROUD (design stage 9, 5.2)
	public static final double TRIBUTE_SCORE = 60.0;
	public static final int ANNEX_MAX_PROVINCES = 2, SURRENDER_PROVINCES = 1;
	public static final int PROVINCE_COST = 4, CAPITAL_COST = 10;
	public static final int LOSER_PAYMENT_MONTHS = 6, ATTACKER_PAYMENT_MONTHS = 12;
	public static final int WHITE_PEACE_MONTHS = 48;
	public static final double WHITE_PEACE_EXHAUSTION = 12.0;
	public static final int STALEMATE_MONTHS = 12;
	public static final double STALEMATE_CHANCE = 0.01;
	public static final double EXHAUSTION_DECAY_MONTHS = 60.0, WAR_EXHAUSTION = 0.15, OCCUPIED_EXHAUSTION = 0.05;

	// 9. Companies
	public static final int HIRE_COST = 40;
}
