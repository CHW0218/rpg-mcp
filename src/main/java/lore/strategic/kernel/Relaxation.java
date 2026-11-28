package lore.strategic.kernel;

/** A value that moves a fixed fraction of the way to its target each step. */
public final class Relaxation {
	private Relaxation() {
	}

	/** value + (target - value) / months. */
	public static double step(double value, double target, double months) {
		return value + (target - value) / months;
	}
}
