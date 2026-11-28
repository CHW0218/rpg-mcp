package lore.strategic.wild;

import lore.strategic.kernel.CreateSite;
import lore.strategic.kernel.Effects;
import lore.strategic.kernel.Reach;
import lore.strategic.kernel.Relations;
import lore.strategic.kernel.Unrest;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.World;

/** Lairs and their raids (spec 10 as revised by 17.12). */
public final class Lairs {
	private Lairs() {
	}

	/** Tick step 10: a lair is removed when the province's devastation falls below 20. */
	public static void monthly(World w) {
		for (Province p : w.provinces) {
			if (p.lair() != null && p.devastation < WildTuning.LAIR_GONE_DEVASTATION) {
				p.setLairTier(0);
			}
		}
	}

	/**
	 * Yearly: a province with devastation above 40 and no lair, that is unowned, or 3 or more steps
	 * from its capital, or has neither a fort nor a friendly army, gains a LAIR with chance
	 * (devastation - 40) / 200.
	 */
	public static void form(World w) {
		for (Province p : w.provinces) {
			if (p.devastation <= WildTuning.LAIR_DEVASTATION || p.lair() != null
					|| p.sites.size() >= WorldTuning.MAX_SITES || !neglected(w, p)) {
				continue;
			}
			if (w.dice.chance((p.devastation - WildTuning.LAIR_DEVASTATION) / WildTuning.LAIR_CHANCE_DIVISOR)) {
				int tier = Math.clamp(WildTuning.LAIR_TIER_BASE + (int) p.devastation / WildTuning.LAIR_TIER_DIVISOR,
						WildTuning.LAIR_TIER_MIN, WildTuning.LAIR_TIER_MAX);
				int event = w.log(new Event.LairFormed(w.now(), p.id));
				Effects.apply(w, new CreateSite(p.id, new Site(SiteKind.LAIR, tier, w.now(), event)));
			}
		}
	}

	private static boolean neglected(World w, Province p) {
		if (p.owner == World.NONE || Reach.dist(w, p) >= WildTuning.LAIR_DISTANCE) {
			return true;
		}
		if (p.fort > 0) {
			return false;
		}
		for (Army a : w.armiesAt(p.id)) {
			if (Relations.friendly(w, Relations.acting(w, a), p.owner)) {
				return false;
			}
		}
		return true;
	}

	/** Yearly: each lair may raid each adjacent province that has no fort and no army. */
	public static void raids(World w) {
		for (Province p : w.provinces) {
			Site lair = p.lair();
			if (lair == null) {
				continue;
			}
			for (int n : p.neighbors) {
				Province target = w.provinces[n];
				if (target.fort == 0 && w.armiesAt(n).isEmpty()
						&& w.dice.chance(WildTuning.RAID_CHANCE_PER_TIER * lair.tier())) {
					target.addDevastation(WildTuning.RAID_DEVASTATION);
					Unrest.add(w, target, WildTuning.RAID_UNREST);
					w.log(new Event.Raid(w.now(), p.id, target.id));
				}
			}
		}
	}
}
