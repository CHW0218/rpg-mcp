package lore.strategic.provinces;

/**
 * The numbers of the provinces module, grouped by section of SPEC-STRATEGIC.md as revised by its
 * sections 16 and 17; the parts of one rule share a line.
 */
public final class ProvincesTuning {
	private ProvincesTuning() {
	}

	// 17.2 Devastation
	public static final double HORDE_LAND_DEVASTATION = 80, HORDE_LAND_MONTHS = 24;
	public static final double WILD_LAND_DEVASTATION = 60, WILD_LAND_MONTHS = 120;
	public static final double RECOVERY_MONTHS = 36, FORT_RECOVERY_MONTHS = 18, OCCUPIED_RECOVERY_MONTHS = 72;
	public static final int LOOT_INTERVAL = 6;
	public static final double LOOT = 10, HORDE_LOOT = 20;

	// 17.3 Unrest and risings
	public static final double UNREST_DEVASTATION_DIVISOR = 20.0, UNREST_OPPRESSED_DIVISOR = 20.0;
	public static final double UNREST_DISTANCE_FACTOR = 0.5, UNREST_EXHAUSTION_DIVISOR = 4.0;
	public static final double UNREST_STEP_FACTOR = 2.0, UNREST_NEUTRAL_STEP = 2, UNREST_BASE = -2.0;
	public static final double UNREST_GARRISON = 3.0, UNREST_TARGET_FACTOR = 20.0, UNREST_MONTHS = 12.0;
	public static final int GARRISON_SIZE = 1000;
	public static final double[] UNREST_TEMPER = {1, -1, 0}; // by side: GRASPING (design stage 9, 5.2)
	public static final double RISING_CHANCE = 0.02;
	public static final double AFTERMATH_MONTHS = 120.0;
	public static final int REBEL_SIZE_PER_PROSPERITY = 300, REBEL_MIL_DIE = 4;
	public static final int REBEL_HOLD_MONTHS = 12, REBEL_CITY_PROSPERITY = 6;
	public static final int WILD_LOSS_DEVASTATION = 40;
	public static final int REBEL_REALM_TREASURY = 30, REBEL_REALM_MAX_DEVASTATION = 40;
	public static final double REBEL_REALM_MANPOWER_SHARE = 0.5;
	public static final int REBEL_TRUCE_MONTHS = 120;

	// 7.2 KINGDOM and CITY acts
	// by Cause: RECONQUEST, UNIFY, CLAIM, LIBERATE, SUBJUGATE, THRONE
	public static final double SETTLE_CHANCE = 0.1;
	public static final int SETTLE_MIN_TREASURY = 150, SETTLE_MAX_DEVASTATION = 35, SETTLE_COST = 100;
	public static final double SETTLE_SHARE_KEPT = 0.4;
	public static final int CITY_SETTLE_LIMIT = 2;
	public static final int FORTIFY_MAX_FORT = 2, FORTIFY_MAX_CITY_FORT = 3;
	public static final double FORTIFY_HOSTILE_OPINION = 0;
	public static final int FORTIFY_COST = 60, FORTIFY_RESERVE = 50;
	public static final double FORT_DECAY_CHANCE = 0.1;
	public static final int DEVELOP_MAX_DEVASTATION = 10, DEVELOP_COST = 20, DEVELOP_RESERVE = 100;
	// Each act's place in the order of 7.2
	public static final int ACT_SETTLE = 5;
	public static final int ACT_FORTIFY = 7, ACT_DEVELOP = 8;

	// 8.2 Battle
	public static final int BATTLEFIELD_YEARS = 50, PLAGUE_VILLAGE_YEARS = 60;

	// 11.4 Migration, 17.11 Prosperity and 11.6 Claims
	public static final int MIGRATION_ASSIMILATED = 2, MIGRATION_MOVED = 1;
	public static final int GROWTH_MAX_DEVASTATION = 15, GROWTH_PEACE_MONTHS = 36;
	public static final double GROWTH_CHANCE = 0.15, DECLINE_DIVISOR = 400.0;

	// 11.7 Province events
	public static final int PLAGUE_MIN_PROSPERITY = 4, PLAGUE_IMMUNITY_YEARS = 20;
	public static final double PLAGUE_CHANCE = 0.004, PLAGUE_SPREAD_CHANCE = 0.25;
	public static final int PLAGUE_PROSPERITY_LOSS = 1, PLAGUE_DEVASTATION = 10, PLAGUE_UNREST = 15;
	public static final int PLAGUE_VILLAGE_TIER = 1;
	public static final double HARVEST_CHANCE = 0.03;
	public static final int HARVEST_UNREST = 25, HARVEST_MONTHS = 12;
	public static final double VAULT_CHANCE = 0.002;
	public static final int VAULT_TIER_BASE = 2, VAULT_TIER_DIE = 2;
	public static final int GOOD_YEAR_MAX_DEVASTATION = 10, GOOD_YEAR_COIN = 5;
	public static final double GOOD_YEAR_CHANCE = 0.02;
}
