package lore.strategic.provinces;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.RealmAct;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.YearPhase;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Devastation, unrest and revolts; sites; migration, prosperity, province events and forts. */
public final class ProvincesModule implements Module {
	@Override
	public String name() {
		return "provinces";
	}

	@Override
	public void install(Registry r) {
		r.monthly(Phase.PROVINCES, Devastation::monthly);
		r.monthly(Phase.PROVINCES, Unrest::monthly);
		r.monthly(Phase.PROVINCES, Revolts::monthly);
		r.monthly(Phase.CLEANUP, Sites::expire);
		r.yearly(YearPhase.MIGRATION, Migration::yearly);
		r.yearly(YearPhase.PROSPERITY, ProsperityChange::yearly);
		r.yearly(YearPhase.PROVINCE_EVENTS, ProvinceEvents::yearly);
		r.yearly(YearPhase.FORTS, FortDecay::yearly);
		r.act(new RealmAct() {
			@Override
			public int order() {
				return ProvincesTuning.ACT_SETTLE;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				return realm.kind.landed() && Domestic.settle(w, realm);
			}
		});
		r.act(new RealmAct() {
			@Override
			public int order() {
				return ProvincesTuning.ACT_FORTIFY;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				return realm.kind.landed() && Domestic.fortify(w, realm);
			}
		});
		r.act(new RealmAct() {
			@Override
			public int order() {
				return ProvincesTuning.ACT_DEVELOP;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				return realm.kind.landed() && Domestic.develop(w, realm);
			}
		});
	}
}
