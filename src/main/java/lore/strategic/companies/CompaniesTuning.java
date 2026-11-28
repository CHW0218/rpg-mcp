package lore.strategic.companies;

/**
 * The numbers of the companies module, grouped by section of SPEC-STRATEGIC.md as revised by its
 * sections 16 and 17; the parts of one rule share a line.
 */
public final class CompaniesTuning {
	private CompaniesTuning() {
	}

	// 7.2 KINGDOM and CITY acts
	// by Cause: RECONQUEST, UNIFY, CLAIM, LIBERATE, SUBJUGATE, THRONE
	public static final double SPONSOR_CHANCE = 0.1;
	public static final int SPONSOR_MIN_TREASURY = 120, SPONSOR_DEVASTATION = 50, SPONSOR_COST = 60;
	// Each act's place in the order of 7.2
	public static final int ACT_SPONSOR = 6;
	// A HORDE (7.3) and a COMPANY (9.2, 9.3) take no 7.2 act; their month in the strategy step comes first
	public static final int ACT_COMPANY = 0;

	// 9. Companies
	public static final int MAX_FREE_COMPANIES = 3;
	public static final double COMPANY_CHANCE = 0.3;
	public static final int COMPANY_BASE_SIZE = 600, COMPANY_SIZE_STEP = 200, COMPANY_SIZE_DIE = 4;
	public static final int COMPANY_MIL_DIE = 4, COMPANY_MIL_BONUS = 2;
	public static final int LAIR_SIZE_PER_TIER = 600, LAIR_WIN_TIERS = 1, LAIR_ROUT_TIERS = 2;
	public static final int LAIR_CLEAR_DEVASTATION = 30;
	public static final int RECLAIM_DEVASTATION_STEP = 3, RECLAIMED_DEVASTATION = 20;
	public static final int HOLD_MONTHS = 24, COMPANY_REALM_STABILITY = 1;
	public static final int IDLE_MONTHS = 12, FREELANCE_DEVASTATION = 30;
	public static final double FREELANCE_CHANCE = 0.2;
	public static final int COMPANY_REALM_TREASURY = 0;
}
