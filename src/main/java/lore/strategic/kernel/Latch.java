package lore.strategic.kernel;

/**
 * Armed when a value falls below {@code armAt}, disarmed when it rises to {@code disarmAt} or
 * above; between the two it holds its state.
 */
public final class Latch {
	private final double armAt;
	private final double disarmAt;
	private boolean armed;

	public Latch(double armAt, double disarmAt) {
		this.armAt = armAt;
		this.disarmAt = disarmAt;
	}

	/** Takes the value's new reading and returns whether the latch is armed. */
	public boolean update(double value) {
		if (value < armAt) {
			armed = true;
		} else if (value >= disarmAt) {
			armed = false;
		}
		return armed;
	}

	/** Whether the latch is armed, without taking a reading. */
	public boolean armed() {
		return armed;
	}
}
