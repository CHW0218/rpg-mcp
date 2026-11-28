package lore.strategic.companies;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.RealmAct;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.YearPhase;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** Free companies: raising, contracts, sponsorship and fights against lairs (spec 9). */
public final class CompaniesModule implements Module {
	@Override
	public String name() {
		return "companies";
	}

	@Override
	public void install(Registry r) {
		r.monthly(Phase.BATTLE, LairFights::monthly);
		r.yearly(YearPhase.COMPANIES, Companies::yearly);
		r.act(new RealmAct() {
			@Override
			public int order() {
				return CompaniesTuning.ACT_COMPANY;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				if (realm.kind != RealmKind.COMPANY) {
					return false;
				}
				Contracts.monthly(w, realm);
				return true;
			}
		});
		r.act(new RealmAct() {
			@Override
			public int order() {
				return CompaniesTuning.ACT_SPONSOR;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				return realm.kind.landed() && Sponsorship.sponsor(w, realm);
			}
		});
	}
}
