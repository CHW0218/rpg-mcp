package lore.strategic.provinces;

import lore.strategic.kernel.CreateSite;
import lore.strategic.kernel.Effects;
import lore.strategic.kernel.Unrest;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Event;
import lore.strategic.model.Good;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.World;

/** Yearly province events (spec 11.7): for each province in id order, the first that fires. */
final class ProvinceEvents {
	private ProvinceEvents() {
	}

	static void yearly(World w) {
		for (Province p : w.provinces) {
			if (plague(w, p) || failedHarvest(w, p) || vault(w, p)) {
				continue;
			}
			goodYear(w, p);
		}
	}

	/** Strikes on its own (prosperity at least 4) or spreads from a neighbour plagued last year. */
	private static boolean plague(World w, Province p) {
		int year = w.year();
		if (year - p.yearLastPlagued <= ProvincesTuning.PLAGUE_IMMUNITY_YEARS) {
			return false;
		}
		boolean struck = p.prosperity >= ProvincesTuning.PLAGUE_MIN_PROSPERITY
				&& w.dice.chance(ProvincesTuning.PLAGUE_CHANCE);
		if (!struck) {
			boolean exposed = false;
			for (int n : p.neighbors) {
				exposed |= w.provinces[n].yearLastPlagued == year - 1;
			}
			struck = exposed && w.dice.chance(ProvincesTuning.PLAGUE_SPREAD_CHANCE);
		}
		if (!struck) {
			return false;
		}
		p.yearLastPlagued = year;
		p.addProsperity(-ProvincesTuning.PLAGUE_PROSPERITY_LOSS);
		p.addDevastation(ProvincesTuning.PLAGUE_DEVASTATION);
		Unrest.add(w, p, ProvincesTuning.PLAGUE_UNREST);
		int event = w.log(new Event.Plague(w.now(), p.id));
		Effects.apply(w, new CreateSite(p.id,
				new Site(SiteKind.PLAGUE_VILLAGE, ProvincesTuning.PLAGUE_VILLAGE_TIER, w.now(), event)));
		return true;
	}

	private static boolean failedHarvest(World w, Province p) {
		if (p.good != Good.GRAIN || !w.dice.chance(ProvincesTuning.HARVEST_CHANCE)) {
			return false;
		}
		Unrest.add(w, p, ProvincesTuning.HARVEST_UNREST);
		p.harvestFailedUntil = w.now() + ProvincesTuning.HARVEST_MONTHS;
		w.log(new Event.FailedHarvest(w.now(), p.id));
		return true;
	}

	/** A VAULT of tier 2 + d2, if the province has room for another site. */
	private static boolean vault(World w, Province p) {
		if (!w.dice.chance(ProvincesTuning.VAULT_CHANCE)) {
			return false;
		}
		int tier = ProvincesTuning.VAULT_TIER_BASE + w.dice.d(ProvincesTuning.VAULT_TIER_DIE);
		if (p.sites.size() < WorldTuning.MAX_SITES) {
			int event = w.log(new Event.Uncovered(w.now(), p.id));
			Effects.apply(w, new CreateSite(p.id, new Site(SiteKind.VAULT, tier, w.now(), event)));
		}
		return true;
	}

	private static void goodYear(World w, Province p) {
		Realm owner = w.realm(p.owner);
		if (owner != null && p.devastation < ProvincesTuning.GOOD_YEAR_MAX_DEVASTATION
				&& w.dice.chance(ProvincesTuning.GOOD_YEAR_CHANCE)) {
			owner.treasury += ProvincesTuning.GOOD_YEAR_COIN * p.prosperity;
			w.log(new Event.GoodYear(w.now(), p.id));
		}
	}
}
