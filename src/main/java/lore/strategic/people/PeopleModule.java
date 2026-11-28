package lore.strategic.people;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.YearPhase;

/** People in power and the stability of realms (spec 11.1, 17.4). */
public final class PeopleModule implements Module {
	@Override
	public String name() {
		return "people";
	}

	@Override
	public void install(Registry r) {
		r.yearly(YearPhase.PEOPLE, Succession::yearly);
		r.yearly(YearPhase.STABILITY, Stability::yearly);
	}
}
