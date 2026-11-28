package lore.strategic.companies;

import static lore.strategic.kernel.Companies.idleNear;

import lore.strategic.kernel.Effects;
import lore.strategic.kernel.Names;
import lore.strategic.kernel.Persons;
import lore.strategic.kernel.RaiseArmy;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** Raising and finding companies (spec 9.1). */
public final class Companies {
	private Companies() {
	}

	/**
	 * Yearly: with fewer than 3 companies, one may be raised in the richest province of a random
	 * realm.
	 */
	public static void yearly(World w) {
		if (w.living(RealmKind.COMPANY).size() >= CompaniesTuning.MAX_FREE_COMPANIES
				|| !w.dice.chance(CompaniesTuning.COMPANY_CHANCE) || w.landed().isEmpty()) {
			return;
		}
		Realm host = w.dice.pick(w.landed());
		Province richest = null;
		for (Province p : w.provinces) {
			if (p.owner == host.id && (richest == null || p.prosperity > richest.prosperity)) {
				richest = p;
			}
		}
		if (richest != null) {
			raise(w, richest, host.people);
		}
	}

	/**
	 * Raises a company in a province: 600 + 200 x d4 men, leader mil d4 + 2, of the primary people
	 * of the realm it is raised in (spec 16 item 17).
	 */
	public static Realm raise(World w, Province p, int people) {
		Realm company = w.newRealm(RealmKind.COMPANY, people);
		int size = CompaniesTuning.COMPANY_BASE_SIZE
				+ CompaniesTuning.COMPANY_SIZE_STEP * w.dice.d(CompaniesTuning.COMPANY_SIZE_DIE);
		int mil = w.dice.d(CompaniesTuning.COMPANY_MIL_DIE) + CompaniesTuning.COMPANY_MIL_BONUS;
		Person leader = Persons.leader(w, company.people, mil);
		company.ruler = leader.id;
		company.name = Names.company(leader.name);
		Effects.apply(w, new RaiseArmy(company.id, size, p.id, leader.id));
		w.log(new Event.CompanyRaised(w.now(), company.id, p.id));
		return company;
	}

	/** The lowest-id IDLE company, or null. */
	public static Realm idle(World w) {
		return idleNear(w, World.NONE, Integer.MAX_VALUE);
	}

	/** True if some company is contracted to clear or hold the province. */
	public static boolean workedOn(World w, int province) {
		for (Realm c : w.living(RealmKind.COMPANY)) {
			if (c.company.worksOn(province)) {
				return true;
			}
		}
		return false;
	}
}
