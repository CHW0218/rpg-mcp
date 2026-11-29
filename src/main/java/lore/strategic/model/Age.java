package lore.strategic.model;

/**
 * The Age, by the great powers living of those the world was made with (code design legends, 4).
 */
public enum Age {
	MYTH, LEGENDS, THREE, TWO, ONE, HEROES, CROWNS;

	private static final int THIRDS = 3;

	public static Age of(World w) {
		long made = w.powers.stream().filter(p -> p.rank == Power.Rank.GREAT).count();
		long living = w.powers.stream().filter(p -> p.rank == Power.Rank.GREAT && p.alive).count();
		if (THIRDS * living >= 2 * made) {
			return MYTH;
		}
		if (THIRDS * living >= made) {
			return LEGENDS;
		}
		if (living > 0) {
			return values()[ONE.ordinal() + 1 - (int) living];
		}
		return w.powers.stream().anyMatch(p -> p.alive) ? HEROES : CROWNS;
	}
}
