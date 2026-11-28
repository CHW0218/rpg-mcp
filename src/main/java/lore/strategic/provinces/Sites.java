package lore.strategic.provinces;

import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Province;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.World;

/** The expiry of old sites (spec 16 item 16). */
public final class Sites {
	private Sites() {
	}

	/** Tick step 10: a BATTLEFIELD is removed after 50 years and a PLAGUE_VILLAGE after 60. */
	public static void expire(World w) {
		for (Province p : w.provinces) {
			p.sites.removeIf(site -> expired(site, w.now()));
		}
	}

	private static boolean expired(Site site, int month) {
		int years = (month - site.monthCreated()) / WorldTuning.MONTHS_PER_YEAR;
		return (site.kind() == SiteKind.BATTLEFIELD && years >= ProvincesTuning.BATTLEFIELD_YEARS)
				|| (site.kind() == SiteKind.PLAGUE_VILLAGE && years >= ProvincesTuning.PLAGUE_VILLAGE_YEARS);
	}
}
