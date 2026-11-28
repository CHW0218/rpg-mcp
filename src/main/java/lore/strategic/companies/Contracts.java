package lore.strategic.companies;

import static lore.strategic.kernel.Companies.army;

import lore.strategic.kernel.Effects;
import lore.strategic.kernel.FoundRealm;
import lore.strategic.kernel.Relations;
import lore.strategic.kernel.Wars;
import lore.strategic.model.Army;
import lore.strategic.model.Company;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Event;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** A company's month by contract state (spec 9.2, 9.3). Lair fights are in {@link LairFights}. */
public final class Contracts {
	private Contracts() {
	}

	public static void monthly(World w, Realm c) {
		Army army = army(w, c);
		if (army == null) {
			return;
		}
		switch (c.company.state) {
		case IDLE -> idle(w, c, army);
		case RECLAIM -> reclaim(w, c, army);
		case HOLD -> hold(w, c, army);
		case WAR -> war(w, c);
		}
	}

	/** After 12 months without a contract, a company may take up an unsponsored reclamation. */
	private static void idle(World w, Realm c, Army army) {
		Company k = c.company;
		k.idleMonths++;
		if (k.idleMonths < CompaniesTuning.IDLE_MONTHS) {
			return;
		}
		int target = freelanceTarget(w, army.province);
		if (target != World.NONE && w.dice.chance(CompaniesTuning.FREELANCE_CHANCE)) {
			k.reclaim(target, World.NONE);
		}
	}

	/**
	 * The nearest unowned province with a lair or devastation at or above 30 that no company works
	 * on.
	 */
	private static int freelanceTarget(World w, int from) {
		int best = World.NONE;
		for (Province p : w.provinces) {
			boolean waste = p.lair() != null || p.devastation >= CompaniesTuning.FREELANCE_DEVASTATION;
			if (p.owner == World.NONE && waste && !Companies.workedOn(w, p.id)
					&& (best == World.NONE || Grid.distance(from, p.id) < Grid.distance(from, best))) {
				best = p.id;
			}
		}
		return best;
	}

	/**
	 * In the province with no lair, the company lowers devastation; below 20 the reclamation is
	 * done.
	 */
	private static void reclaim(World w, Realm c, Army army) {
		Company k = c.company;
		Province p = w.provinces[k.target];
		if (army.province != p.id || p.lair() != null) {
			return;
		}
		if (p.devastation >= CompaniesTuning.RECLAIMED_DEVASTATION) {
			p.addDevastation(-CompaniesTuning.RECLAIM_DEVASTATION_STEP);
		}
		if (p.devastation >= CompaniesTuning.RECLAIMED_DEVASTATION) {
			return;
		}
		Realm sponsor = w.realm(k.sponsor);
		if (p.owner == World.NONE) {
			k.state = CompanyState.HOLD;
			k.holdMonths = 0;
		} else if (sponsor != null && sponsor.alive && p.owner == sponsor.id) {
			Wars.release(w, c);
			if (sponsor.capital != World.NONE && sponsor.capital != army.province) {
				army.orderTo(sponsor.capital);
			}
		} else {
			Wars.release(w, c);
		}
	}

	/**
	 * Holding unowned land: after 24 consecutive months without a lost battle the company founds a
	 * KINGDOM.
	 */
	private static void hold(World w, Realm c, Army army) {
		Company k = c.company;
		Province p = w.provinces[k.target];
		if (p.owner != World.NONE) {
			Wars.release(w, c);
			return;
		}
		if (army.province != p.id) {
			return;
		}
		k.holdMonths++;
		if (k.holdMonths < CompaniesTuning.HOLD_MONTHS) {
			return;
		}
		Realm sponsor = w.realm(k.sponsor);
		Effects.apply(w, new FoundRealm(RealmKind.KINGDOM, p.id, c.id, CompaniesTuning.COMPANY_REALM_STABILITY,
				CompaniesTuning.COMPANY_REALM_TREASURY));
		Realm r = w.realms.getLast();
		if (sponsor != null && sponsor.alive && Wars.canAlly(sponsor)) {
			Wars.ally(w, r.id, sponsor.id);
		}
		w.log(new Event.RealmFounded(w.now(), p.id, r.id, r.ruler, c.id));
	}

	/** A war contract ends when the employer is at peace, gone or out of money. */
	private static void war(World w, Realm c) {
		Realm employer = w.realm(c.company.employer);
		if (employer == null || !employer.alive || employer.treasury < 0 || !Relations.atWar(w, employer)) {
			Wars.release(w, c);
		}
	}
}
