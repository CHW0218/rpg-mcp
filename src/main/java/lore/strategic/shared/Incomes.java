package lore.strategic.shared;

import lore.strategic.model.CompanyState;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/**
 * A realm's income, max manpower and upkeep (spec 5.2 as revised by 16 items 5 and 6 and by 17.1).
 */
public final class Incomes {
	private Incomes() {
	}

	/**
	 * What a province yields its owner: its income multiplied by its reach. It pays only if its
	 * owner controls it.
	 */
	public static double provinceIncome(World w, Province p) {
		return provinceIncome(w, p, Reach.dist(w, p));
	}

	private static double provinceIncome(World w, Province p, int dist) {
		double income = p.prosperity * (1 - p.devastation / WorldTuning.PERCENT)
				* (1 + WorldTuning.PRICE_INCOME_FACTOR * w.priceRatio[p.good.ordinal()]) * Reach.of(dist);
		return p.harvestFailed(w.month) ? income * WorldTuning.FAILED_HARVEST_FACTOR : income;
	}

	/**
	 * Sets the realm's income and max manpower from its paying provinces, each weighted by its
	 * reach; max manpower is multiplied by 0.8 + 0.1 x (step - 1) (stage 1 spec c.3). Income is x
	 * 1.1 under a grasping ruler and x 0.92 under an open-handed one (design stage 9, 5.2).
	 */
	public static void assess(World w, Realm r) {
		if (!r.kind.landed()) {
			r.income = 0;
			r.maxManpower = 0;
			return;
		}
		int[] dist = Reach.distances(w, r);
		double income = 0;
		double prosperity = 0;
		for (Province p : w.provinces) {
			if (p.owner == r.id && p.controller == r.id) {
				income += provinceIncome(w, p, dist[p.id]);
				prosperity += p.prosperity * Reach.of(dist[p.id]);
			}
		}
		double factor = r.kind == RealmKind.CITY ? WorldTuning.CITY_INCOME_FACTOR : 1.0;
		r.income = (int) Math.floor(income * factor * WorldTuning.INCOME_TEMPER[Persons.side(w, r, Trait.GRASPING)]);
		double cohesion = WorldTuning.MANPOWER_STEP_BASE
				+ WorldTuning.MANPOWER_PER_STEP * (r.step - WorldTuning.STEP_MIN);
		r.maxManpower = (int) Math.floor(WorldTuning.MANPOWER_PER_PROSPERITY * prosperity * cohesion);
	}

	/**
	 * Upkeep: armies, the forts of provinces the realm owns and controls, and 10 a month for each
	 * company on a war contract with this realm (spec 9.3).
	 */
	public static int upkeep(World w, Realm r) {
		if (!r.kind.landed()) {
			return 0;
		}
		int cost = Math.ceilDiv(Armies.total(w, r.id), WorldTuning.ROUND_UNIT);
		for (Province p : w.provinces) {
			if (p.owner == r.id && p.controller == r.id) {
				cost += p.fort;
			}
		}
		for (Realm c : w.living(RealmKind.COMPANY)) {
			if (c.company.state == CompanyState.WAR && c.company.employer == r.id) {
				cost += WorldTuning.CONTRACT_UPKEEP;
			}
		}
		return cost;
	}
}
