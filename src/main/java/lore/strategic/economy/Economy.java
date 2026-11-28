package lore.strategic.economy;

import static lore.strategic.kernel.Economy.assess;
import static lore.strategic.kernel.Economy.upkeep;

import lore.strategic.kernel.Armies;
import lore.strategic.kernel.Relations;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Rounding;
import lore.strategic.model.World;

/**
 * Realm economy (spec 5.2 as revised by 16 items 5 and 6 and by 17.1, 17.5): the monthly accounts.
 * Only KINGDOMs and CITYs have one.
 */
public final class Economy {
	private Economy() {
	}

	public static void monthly(World w) {
		for (Realm r : w.landed()) {
			realm(w, r);
		}
	}

	/**
	 * One realm's month: income, tribute, upkeep, the leak of a full treasury, debt, standing down,
	 * manpower.
	 */
	public static void realm(World w, Realm r) {
		assess(w, r);
		r.treasury += r.income - payTribute(w, r) - upkeep(w, r);
		if (r.treasury > 0) {
			r.treasury -= (int) Math.ceil(EconomyTuning.TREASURY_DECAY * r.treasury);
		}
		debt(w, r);
		standDown(w, r);
		int recovery = Math.ceilDiv(r.maxManpower, EconomyTuning.MANPOWER_RECOVERY_MONTHS);
		r.manpower = Math.min(r.maxManpower, r.manpower + recovery);
	}

	/**
	 * Debt. With a negative treasury every army loses 5% to desertion. Below -6 x base income the
	 * realm goes bankrupt, unless it did so in the last 120 months; in that time its treasury is
	 * held at that limit.
	 */
	private static void debt(World w, Realm r) {
		if (r.treasury >= 0) {
			return;
		}
		for (Army a : w.armiesOf(r.id)) {
			Armies.lose(w, a, Rounding.loss(a.size, EconomyTuning.DESERTION));
		}
		int limit = (int) Math.ceil(-EconomyTuning.DEBT_LIMIT_MONTHS * baseIncome(w, r));
		if (r.treasury >= limit) {
			return;
		}
		if (w.now() - r.lastBankruptMonth <= EconomyTuning.BANKRUPTCY_RESPITE_MONTHS) {
			r.treasury = limit;
		} else {
			bankrupt(w, r);
		}
	}

	private static void bankrupt(World w, Realm r) {
		for (Army a : w.armiesOf(r.id)) {
			Armies.resize(w, a, Rounding.round250(a.size / (double) WorldTuning.HALF));
		}
		r.addStability(-WorldTuning.STABILITY_STEP);
		r.treasury = 0;
		r.lastBankruptMonth = w.now();
		w.stats.bankruptcies++;
		w.log(new Event.Bankrupt(w.now(), r.id));
	}

	/**
	 * A realm with no war, no horde in its scope and no rebels on its land, whose armies exceed its
	 * standing target: the largest army loses round250(10% of the excess), at least 250; half the
	 * men return to manpower.
	 */
	private static void standDown(World w, Realm r) {
		int excess = Armies.total(w, r.id) - standingTarget(r);
		if (excess <= 0 || Relations.inWar(w, r.id) || Relations.facesHorde(w, r)
				|| !Relations.intruders(w, r, false).isEmpty()) {
			return;
		}
		Army largest = Armies.largest(w.armiesOf(r.id));
		int men = Math.max(EconomyTuning.DEMOBILIZE_MIN, Rounding.round250(EconomyTuning.DEMOBILIZE_SHARE * excess));
		men = Math.min(men, largest.size);
		Armies.lose(w, largest, men);
		int returned = (int) (EconomyTuning.DEMOBILIZE_RETURN_SHARE * men);
		r.manpower = Math.max(r.manpower, Math.min(r.maxManpower, r.manpower + returned));
	}

	/** The standing target in peace: 25% of max manpower, 15% for a CITY. */
	public static int standingTarget(Realm r) {
		double share = r.kind == RealmKind.CITY ? WorldTuning.CITY_STANDING_SHARE : WorldTuning.STANDING_SHARE;
		return (int) (share * r.maxManpower);
	}

	/** The sum of the prosperity of the provinces the realm owns, x 1.5 for a CITY. */
	public static double baseIncome(World w, Realm r) {
		int prosperity = 0;
		for (Province p : w.provinces) {
			if (p.owner == r.id) {
				prosperity += p.prosperity;
			}
		}
		return r.kind == RealmKind.CITY ? prosperity * WorldTuning.CITY_INCOME_FACTOR : prosperity;
	}

	/** A realm with a living overlord pays it 20% of its income, rounded down. */
	private static int payTribute(World w, Realm r) {
		Realm lord = w.realm(r.overlord);
		if (lord == null || !lord.alive) {
			return 0;
		}
		int tribute = (int) Math.floor(EconomyTuning.TRIBUTE_SHARE * r.income);
		lord.treasury += tribute;
		return tribute;
	}
}
