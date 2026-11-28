package lore.strategic.economy;

/**
 * The numbers of the economy module, grouped by section of SPEC-STRATEGIC.md as revised by its
 * sections 16 and 17; the parts of one rule share a line.
 */
public final class EconomyTuning {
	private EconomyTuning() {
	}

	// 5.1 Prices
	public static final double WAR_SUPPLY_FACTOR = 0.7;
	public static final double MIN_SUPPLY = 0.01, PRICE_MIN = 0.5, PRICE_MAX = 3.0;

	// 5.2 Realm economy
	public static final double TRIBUTE_SHARE = 0.2;
	public static final double TREASURY_DECAY = 0.02, DESERTION = 0.05;
	public static final double DEMOBILIZE_SHARE = 0.1, DEMOBILIZE_RETURN_SHARE = 0.5;
	public static final int DEMOBILIZE_MIN = 250;
	public static final int DEBT_LIMIT_MONTHS = 6, BANKRUPTCY_RESPITE_MONTHS = 120;
	public static final int MANPOWER_RECOVERY_MONTHS = 120;
	public static final int BANKRUPTCY_TOKENS = -3; // stage 1 spec c.2

	// 7.2 KINGDOM and CITY acts
	// Each act's place in the order of 7.2
	public static final int ACT_RECRUIT = 9;
}
