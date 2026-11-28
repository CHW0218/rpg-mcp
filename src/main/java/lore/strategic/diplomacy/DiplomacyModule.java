package lore.strategic.diplomacy;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.RealmAct;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.YearPhase;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Opinion upkeep, alliances, policy toward peoples and claims. */
public final class DiplomacyModule implements Module {
	@Override
	public String name() {
		return "diplomacy";
	}

	@Override
	public void install(Registry r) {
		r.monthly(Phase.OPINION, Opinion::monthly);
		r.yearly(YearPhase.POLICY, PolicyShifts::yearly);
		r.yearly(YearPhase.CLAIMS, Claims::yearly);
		r.act(new RealmAct() {
			@Override
			public int order() {
				return DiplomacyTuning.ACT_ALLY;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				return realm.kind.landed() && Diplomacy.ally(w, realm);
			}
		});
	}
}
