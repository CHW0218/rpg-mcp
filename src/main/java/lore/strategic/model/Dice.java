package lore.strategic.model;

import java.util.List;

/** The source of randomness (spec 0). */
public interface Dice {
	/** A uniform integer 1..n. */
	int d(int n);

	/** A uniform double in [0, 1). */
	double uniform();

	default boolean chance(double p) {
		return uniform() < p;
	}

	default <T> T pick(List<T> list) {
		return list.get(d(list.size()) - 1);
	}
}
