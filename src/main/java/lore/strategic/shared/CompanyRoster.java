package lore.strategic.shared;

import lore.strategic.model.Army;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Grid;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** Finding companies and their armies (spec 9.1). */
public final class CompanyRoster {
	private CompanyRoster() {
	}

	/** The lowest-id IDLE company within the given steps of a province, or null. */
	public static Realm idleNear(World w, int province, int range) {
		for (Realm c : w.living(RealmKind.COMPANY)) {
			Army army = army(w, c);
			if (c.company.state == CompanyState.IDLE && army != null
					&& (province == World.NONE || Grid.distance(army.province, province) <= range)) {
				return c;
			}
		}
		return null;
	}

	/** A company's one army, or null. */
	public static Army army(World w, Realm company) {
		for (Army a : w.armies) {
			if (a.realm == company.id) {
				return a;
			}
		}
		return null;
	}
}
