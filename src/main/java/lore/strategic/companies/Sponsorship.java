package lore.strategic.companies;

import lore.strategic.kernel.Borders;
import lore.strategic.kernel.Wars;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** Act 6 (spec 7.2): sponsoring a reclamation. */
final class Sponsorship {
	private Sponsorship() {
	}

	/**
	 * Pays an idle company, or a new one raised in the capital, to clear the lowest-id province in
	 * need.
	 */
	static boolean sponsor(World w, Realm r) {
		if (r.treasury < CompaniesTuning.SPONSOR_MIN_TREASURY || r.capital == World.NONE) {
			return false;
		}
		Province target = target(w, r);
		if (target == null || !w.dice.chance(CompaniesTuning.SPONSOR_CHANCE)) {
			return false;
		}
		r.treasury -= CompaniesTuning.SPONSOR_COST;
		Realm company = Companies.idle(w);
		if (company == null) {
			company = Companies.raise(w, w.provinces[r.capital], r.people);
		}
		Wars.release(w, company);
		company.company.reclaim(target.id, r.id);
		w.log(new Event.Contract(w.now(), r.id, company.id, target.id, World.NONE));
		return true;
	}

	/**
	 * An owned province with a lair, or an adjacent unowned province with a lair or devastation at
	 * or above 50, where no horde army stands. A province a company already works on is passed
	 * over.
	 */
	private static Province target(World w, Realm r) {
		for (Province p : w.provinces) {
			boolean owned = p.owner == r.id && p.lair() != null;
			boolean waste = p.owner == World.NONE && Borders.adjacentTo(w, r.id, p.id)
					&& (p.lair() != null || p.devastation >= CompaniesTuning.SPONSOR_DEVASTATION);
			if ((owned || waste) && !hordeArmyAt(w, p) && !Companies.workedOn(w, p.id)) {
				return p;
			}
		}
		return null;
	}

	private static boolean hordeArmyAt(World w, Province p) {
		for (Army a : w.armiesAt(p.id)) {
			if (w.realm(a.realm).kind == RealmKind.HORDE) {
				return true;
			}
		}
		return false;
	}
}
