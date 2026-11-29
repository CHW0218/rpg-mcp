package lore.strategic.legends;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.YearPhase;

/** The powers of the wild: their sleep and their deeds (code design legends, sections 2 to 4). */
public final class LegendsModule implements Module {
	@Override
	public String name() {
		return "legends";
	}

	@Override
	public void install(Registry r) {
		r.yearly(YearPhase.LAIRS, Deeds::yearly);
		r.monthly(Phase.REALMS, Deeds::monthly);
	}
}
