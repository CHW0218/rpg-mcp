package lore.strategic.diplomacy;

/**
 * The numbers of the diplomacy module, grouped by section of SPEC-STRATEGIC.md as revised by its
 * sections 16 and 17; the parts of one rule share a line.
 */
public final class DiplomacyTuning {
	private DiplomacyTuning() {
	}

	// 7.2 KINGDOM and CITY acts
	// by Cause: RECONQUEST, UNIFY, CLAIM, LIBERATE, SUBJUGATE, THRONE
	public static final double ALLY_CHANCE = 0.3;
	public static final double[] ALLY_TEMPER = {2, 0, 1}; // by side: TRUSTING (design stage 9, 5.2)
	public static final int THREAT_RANGE = 2;
	public static final double THREAT_MAX_OPINION = -20, THREAT_OWN_OPINION = -30, THREAT_STRENGTH_RATIO = 0.8;
	public static final double PARTNER_MIN_OPINION = 10;
	// Each act's place in the order of 7.2
	public static final int ACT_ALLY = 4;

	// 17.4 Stability and 11.3 Policy toward peoples
	public static final double OPPRESS_CHANCE = 0.1, OPPRESS_MIN_SHARE = 0.05;
	public static final int RELENT_MIN_ADM = 3, RELENT_YEARS = 10;
	public static final double RELENT_CHANCE = 0.3;
	public static final int ACCEPT_MIN_ADM = 4;
	public static final double ACCEPT_CHANCE = 0.1, ACCEPT_MIN_SHARE = 0.25;

	// 11.4 Migration, 17.11 Prosperity and 11.6 Claims
	public static final int CLAIM_MIN_DIP = 3, CLAIM_YEARS = 25;
	public static final double CLAIM_CHANCE = 0.15;
	public static final double[] CLAIM_TEMPER = {2, 0, 1}; // by side: RESTLESS (design stage 9, 5.2)

	/**
	 * A core on land the realm does not own lasts 50 years among another people, 150 among its own.
	 */
	public static final int[] CORE_MONTHS = {600, 1800};
}
