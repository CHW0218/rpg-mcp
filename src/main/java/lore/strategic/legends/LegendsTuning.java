package lore.strategic.legends;

/** The numbers of the powers of the wild (code design legends, sections 2 and 3). */
public final class LegendsTuning {
	private LegendsTuning() {
	}

	// Section 2, at the world's making: 4 to 6 great and 8 to 12 lesser; no two greats within four steps
	public static final int GREAT_BASE = 3, GREAT_DIE = 3, LESSER_BASE = 7, LESSER_DIE = 5, GREAT_APART = 4;
	// By Rank (great, lesser): might in men (a great's at least 2.5 x a lesser's), sleep, raid, harm, reach
	public static final int[] MIGHT = {1800, 720};
	public static final int[][] SLEEP_YEARS = {{10, 40}, {2, 10}};
	public static final int WAKE_MIN = 3, WAKE_MAX = 10;
	public static final double[] RAID_CHANCE = {0.11, 0.045}, DAMAGE = {25, 10};
	public static final int[] REACH = {2, 1};

	// Section 3, the deeds, by yearly chances while awake. A raid is named when it takes a tenth of a treasury or more.
	public static final double UNREST = 10, TAKE_SHARE = 0.05, THING_CHANCE = 0.05, NAMED_SHARE = 0.1;
	public static final int RICH = 8;
	// Tribute from a realm harmed twice in this many years; once broken, not offered again for GRUDGE_YEARS
	public static final int TRIBUTE_YEARS = 10, TRIBUTE = 30, GRUDGE_YEARS = 20;
	// Hunts: a harmed realm's host of at most HOST_MEN, or an idle company within these road days; each
	// hunts a power at most once in HUNT_YEARS
	// Hunts by Season from winter: as war (spring half again), never in winter, a year averaging one
	public static final double[] HUNT_SEASON = {0, 1.71, 1.14, 1.14};
	public static final double[] HOST_HUNT = {1.0, 0.05}; // by Rank
	public static final double COMPANY_HUNT = 0.03, BOUNTY_GROWTH = 0.1;
	public static final int HOST_MEN = 3000, COMPANY_DAYS = 6, BOUNTY = 100, HUNT_YEARS = 10;
	// A power in battle: its skill by Rank; dead routed below DEATH_SHARE of full might, asleep below
	// SLEEP_SHARE; in sleep it regains its full might over RECOVERY_MONTHS, by Rank
	public static final int[] SKILL = {3, 1}, RECOVERY_MONTHS = {720, 240};
	public static final double DEATH_SHARE = 0.2, SLEEP_SHARE = 0.5;
	// The hoard a dead power leaves, by Rank
	public static final int[] HOARD_TIER = {4, 3};

	// Temper, by side (the trait named, its pair, neither)
	public static final double[] TAKE_TEMPER = {2, 0.5, 1}; // GRASPING
	public static final double[] SLEEP_TEMPER = {2, 0.5, 1}; // CONTENT
}
