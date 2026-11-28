package lore.strategic.strategy;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.Registry;

/** Each month, each living realm takes at most one strategic act (spec 7). */
public final class StrategyModule implements Module {
	@Override
	public String name() {
		return "strategy";
	}

	@Override
	public void install(Registry r) {
		r.monthly(Phase.STRATEGY, w -> Strategy.monthly(w, r.acts()));
	}
}
