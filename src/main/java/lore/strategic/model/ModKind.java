package lore.strategic.model;

import lore.strategic.kernel.WorldTuning;

/** Kinds of decaying opinion modifier (spec 7.1, 17.8). */
public enum ModKind {
	TOOK_PROVINCE, HELPED_IN_WAR, REFUSED_CALL, AGGRESSION;

	/** The modifier's value when it is created. */
	public double startValue() {
		return WorldTuning.MODIFIER_VALUE[ordinal()];
	}

	/** How far the value moves toward zero each month. */
	public double decay() {
		return WorldTuning.MODIFIER_DECAY[ordinal()];
	}
}
