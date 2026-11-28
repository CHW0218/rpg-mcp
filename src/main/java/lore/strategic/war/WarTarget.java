package lore.strategic.war;

import java.util.List;
import lore.strategic.model.Cause;

/**
 * A realm that could be attacked for a cause: the provinces that justify it and the strength ratio
 * (spec 17.7).
 */
public record WarTarget(int realm, Cause cause, List<Integer> provinces, double ratio) {

	/** The cause's weight multiplied by min(2, strength ratio). */
	public double weight() {
		return WarTuning.CAUSE_WEIGHT[cause.ordinal()] * Math.min(WarTuning.WAR_WEIGHT_MAX_RATIO, ratio);
	}
}
