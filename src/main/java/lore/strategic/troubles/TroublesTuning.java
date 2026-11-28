package lore.strategic.troubles;

/** The numbers of the troubles module (code design stage 4, section 2). */
public final class TroublesTuning {
	private TroublesTuning() {
	}

	// Chances a year to begin
	public static final double BANDITS_BASE = 0.025, BANDITS_PER_POINT = 1.0 / 500, BANDITS_AT_WAR = 0.04,
			FORT_FACTOR = 0.5;
	public static final double BEASTS_BASE = 0.02, BEASTS_WILD = 0.06, BEASTS_LAIR = 0.06;
	public static final double FEUD_BASE = 0.02, FEUD_COURT = 0.04;
	public static final int FEUD_PROSPERITY = 6;

	// Severity: 1 and one more for each that holds
	public static final double BANDITS_GRAVE = 40;
	public static final int FEUD_RICH = 8, FEUD_WEAK_STEP = 2;

	// Monthly effects per point of severity
	public static final double UNREST = 0.5, BEASTS_DEVASTATION = 0.3, BEASTS_DEVASTATION_CAP = 40;

	// Ending, rolled yearly once a trouble is this old
	public static final int END_AFTER_MONTHS = 12;
	public static final double BANDITS_END = 0.4, BANDITS_END_ARMY = 0.75, BEASTS_END = 0.35, FEUD_END = 0.45;
}
