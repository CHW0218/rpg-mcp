package lore.strategic;

import java.util.ArrayDeque;
import java.util.Deque;
import lore.strategic.model.Dice;

/**
 * Dice that return scripted values in order. When a script runs out, a die shows 1 and a uniform
 * draw is just below 1, so every unscripted chance fails.
 */
final class ScriptedDice implements Dice {
	private static final double NEVER = 0.999999;
	private final Deque<Integer> rolls = new ArrayDeque<>();
	private final Deque<Double> draws = new ArrayDeque<>();

	/** Queues results for the next calls to d(n). */
	ScriptedDice rolls(int ... values) {
		for (int v : values) {
			rolls.add(v);
		}
		return this;
	}

	/** Queues results for the next calls to uniform(), and so to chance(p). */
	ScriptedDice draws(double ... values) {
		for (double v : values) {
			draws.add(v);
		}
		return this;
	}

	@Override
	public int d(int n) {
		return rolls.isEmpty() ? 1 : rolls.poll();
	}

	@Override
	public double uniform() {
		return draws.isEmpty() ? NEVER : draws.poll();
	}
}
