package lore.strategic.economy;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.RealmAct;
import lore.strategic.kernel.Registry;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Prices, the realms' accounts and recruiting in peace. */
public final class EconomyModule implements Module {
	@Override
	public String name() {
		return "economy";
	}

	@Override
	public void install(Registry r) {
		r.monthly(Phase.PRICES, Prices::update);
		r.monthly(Phase.ECONOMY, Economy::monthly);
		r.act(new RealmAct() {
			@Override
			public int order() {
				return EconomyTuning.ACT_RECRUIT;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				return realm.kind.landed() && Levies.recruitForPeace(w, realm);
			}
		});
	}
}
