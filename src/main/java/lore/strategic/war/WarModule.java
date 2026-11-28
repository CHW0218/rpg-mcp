package lore.strategic.war;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.RealmAct;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.Relations;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Orders and movement, battles, sieges, exhaustion and peace; going to war. */
public final class WarModule implements Module {
	@Override
	public String name() {
		return "war";
	}

	@Override
	public void install(Registry r) {
		r.monthly(Phase.ORDERS, ArmyOrders::monthly);
		r.monthly(Phase.ORDERS, Movement::monthly);
		r.monthly(Phase.BATTLE, Battles::monthly);
		r.monthly(Phase.SIEGE, Sieges::monthly);
		r.monthly(Phase.PEACE, Exhaustion::monthly);
		r.monthly(Phase.PEACE, Peace::monthly);
		r.act(new RealmAct() {
			@Override
			public int order() {
				return WarTuning.ACT_AT_WAR;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				return realm.kind.landed() && Relations.atWar(w, realm) && WarEffort.act(w, realm);
			}
		});
		r.act(new RealmAct() {
			@Override
			public int order() {
				return WarTuning.ACT_DECLARE_WAR;
			}

			@Override
			public boolean attempt(World w, Realm realm) {
				return realm.kind.landed() && WarDeclaration.attempt(w, realm);
			}
		});
	}
}
