package lore.strategic.wild;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.RealmAct;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.YearPhase;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** Lairs and raids, hordes and incursions, and the Great Incursion. */
public final class WildModule implements Module {
	@Override
	public String name() {
		return "wild";
	}

	@Override
	public void install(Registry r) {
		r.monthly(Phase.CLEANUP, Lairs::monthly);
		r.yearly(YearPhase.PROVINCE_EVENTS, Hordes::settle);
		r.yearly(YearPhase.PROVINCE_EVENTS, Hordes::incursion);
		r.yearly(YearPhase.LAIRS, Lairs::form);
		r.yearly(YearPhase.LAIRS, Lairs::raids);
		r.yearly(YearPhase.CRISIS, GreatIncursion::yearly);
		r.act(new RealmAct() {
			@Override
			public int order() {
				return WildTuning.ACT_HORDE;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				if (realm.kind != RealmKind.HORDE) {
					return false;
				}
				Hordes.grow(w, realm);
				return true;
			}
		});
	}
}
