package lore.strategic.war;

import java.util.List;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.shared.CompanyRoster;
import lore.strategic.shared.Incomes;
import lore.strategic.shared.Recruiting;
import lore.strategic.shared.Relations;
import lore.strategic.shared.Strength;
import lore.strategic.shared.Wars;

/** Act 1 (spec 7.2): what a realm at war does with its month. */
public final class WarEffort {
	private WarEffort() {
	}

	/**
	 * Recruits toward full strength if it can afford to, and hires a company if outmatched. Always
	 * the act.
	 */
	static boolean act(World w, Realm r) {
		if (r.treasury >= WarTuning.WAR_RECRUIT_UPKEEP_MONTHS * Incomes.upkeep(w, r)) {
			recruitForWar(w, r);
		}
		if (r.treasury >= WarTuning.HIRE_MIN_TREASURY && r.capital != World.NONE) {
			hireIfOutmatched(w, r);
		}
		return true;
	}

	/** Recruits toward the target of war: all of max manpower. */
	private static void recruitForWar(World w, Realm r) {
		Recruiting.recruit(w, r, (int) (WarTuning.WAR_STANDING_SHARE * r.maxManpower));
	}

	private static void hireIfOutmatched(World w, Realm r) {
		int enemy = outmatchedBy(w, r);
		Realm company = enemy != World.NONE ? CompanyRoster.idleNear(w, r.capital, WarTuning.HIRE_RANGE) : null;
		if (company != null) {
			r.treasury -= WarTuning.HIRE_COST;
			Wars.release(w, company);
			company.company.fightFor(r.id);
			w.log(new Event.Contract(w.now(), r.id, company.id, World.NONE, enemy));
		}
	}

	/**
	 * Compares this realm's side with the enemy's: in its lowest-id War, the two sides; otherwise
	 * this realm and its allies against the hordes and rebels on its own or core land. Returns the
	 * enemy if this side is the weaker, else World.NONE.
	 */
	public static int outmatchedBy(World w, Realm r) {
		War war = firstWar(w, r.id);
		double mine;
		double theirs = 0;
		int enemy;
		if (war != null) {
			boolean attacking = war.onAttackerSide(r.id);
			mine = Strength.ofSide(w, war, attacking);
			theirs = Strength.ofSide(w, war, !attacking);
			enemy = attacking ? war.defender : war.attacker;
		} else {
			List<Realm> intruders = Relations.intruders(w, r, true);
			if (intruders.isEmpty()) {
				return World.NONE;
			}
			mine = Strength.withAllies(w, r.id);
			for (Realm intruder : intruders) {
				theirs += Strength.of(w, intruder.id);
			}
			enemy = intruders.get(0).id;
		}
		return mine < theirs ? enemy : World.NONE;
	}

	private static War firstWar(World w, int realm) {
		for (War war : w.wars) {
			if (war.involves(realm)) {
				return war;
			}
		}
		return null;
	}
}
