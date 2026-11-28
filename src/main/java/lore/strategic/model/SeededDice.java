package lore.strategic.model;

import java.util.SplittableRandom;

/** Dice backed by the run's single SplittableRandom. */
public final class SeededDice implements Dice {
	private final SplittableRandom random;

	public SeededDice(long seed) {
		this.random = new SplittableRandom(seed);
	}

	@Override
	public int d(int n) {
		return random.nextInt(n) + 1;
	}

	@Override
	public double uniform() {
		return random.nextDouble();
	}
}
