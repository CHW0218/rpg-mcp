package lore.strategic.troubles;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.YearPhase;

/** Bandits, beasts and feuds in a province (code design stage 4, section 2). */
public final class TroublesModule implements Module {
	@Override
	public String name() {
		return "troubles";
	}

	@Override
	public void install(Registry r) {
		r.monthly(Phase.PROVINCES, Troubles::monthly);
		r.yearly(YearPhase.PROVINCE_EVENTS, Troubles::yearly);
	}
}
