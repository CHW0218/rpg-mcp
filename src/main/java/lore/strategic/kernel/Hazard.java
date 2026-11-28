package lore.strategic.kernel;

import lore.strategic.model.Dice;

/** A chance roll for an event that counts how often it was rolled and how often it fired. */
public final class Hazard {
	private final String name;
	private int rolls;
	private int firings;

	public Hazard(String name) {
		this.name = name;
	}

	/** Asks the dice once, as {@code dice.chance(chance)}, and counts the roll and any firing. */
	public boolean fires(Dice dice, double chance) {
		rolls++;
		boolean fired = dice.chance(chance);
		if (fired) {
			firings++;
		}
		return fired;
	}

	public String name() {
		return name;
	}

	public int rolls() {
		return rolls;
	}

	public int firings() {
		return firings;
	}
}
