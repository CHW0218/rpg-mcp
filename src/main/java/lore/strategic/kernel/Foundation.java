package lore.strategic.kernel;

import lore.strategic.model.Army;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** Founding a KINGDOM or CITY on a province by rebels (spec 6.2) or a company (spec 9.2). */
public final class Foundation {
	private Foundation() {
	}

	/**
	 * Replaces a rebel realm or company by a new landed realm on the province: its leader becomes
	 * ruler, its army the realm's army, its people the realm's primary people. The realm starts
	 * with a core on the province and no manpower.
	 */
	public static void found(World w, RealmKind kind, Province p, Realm founders, int stability, int treasury) {
		Realm r = w.newRealm(kind, founders.people);
		r.name = Names.landed(kind, p.name);
		r.stability = stability;
		r.treasury = treasury;
		for (Army a : w.armiesOf(founders.id)) {
			a.realm = r.id;
			a.leader = World.NONE;
			a.clearOrders();
		}
		Person leader = w.person(founders.ruler);
		Realms.remove(w, founders);
		Realms.transfer(w, p, r.id);
		r.capital = p.id;
		p.cores.add(r.id);
		if (leader != null && leader.alive) {
			Persons.crown(w, r, leader);
		} else {
			int age = WorldTuning.NEW_RULER_BASE_AGE + w.dice.d(WorldTuning.NEW_RULER_AGE_DIE);
			Persons.enthrone(w, r, Persons.ruler(w, r.people, age));
		}
		r.ambition = Ambitions.choose(w, r);
		w.stats.landedFounded++;
	}
}
