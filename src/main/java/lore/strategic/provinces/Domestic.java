package lore.strategic.provinces;

import lore.strategic.kernel.AddCore;
import lore.strategic.kernel.Borders;
import lore.strategic.kernel.ChangeOwner;
import lore.strategic.kernel.Effects;
import lore.strategic.kernel.Opinion;
import lore.strategic.kernel.Realms;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** Acts 5, 7 and 8 (spec 7.2): settling, fortifying and developing. */
public final class Domestic {
	private Domestic() {
	}

	/**
	 * Act 5: settles the lowest-id adjacent unowned province that is fit, with probability 0.1. A
	 * CITY that owns 2 provinces settles no more.
	 */
	public static boolean settle(World w, Realm r) {
		boolean fullCity = r.kind == RealmKind.CITY
				&& Realms.owned(w, r.id).size() >= ProvincesTuning.CITY_SETTLE_LIMIT;
		if (r.treasury < ProvincesTuning.SETTLE_MIN_TREASURY || fullCity) {
			return false;
		}
		for (Province p : w.provinces) {
			boolean fit = p.owner == World.NONE && p.devastation < ProvincesTuning.SETTLE_MAX_DEVASTATION
					&& p.lair() == null && w.armiesAt(p.id).isEmpty() && Borders.adjacentTo(w, r.id, p.id);
			if (!fit) {
				continue;
			}
			if (!w.dice.chance(ProvincesTuning.SETTLE_CHANCE)) {
				return false;
			}
			r.treasury -= ProvincesTuning.SETTLE_COST;
			Effects.apply(w, new ChangeOwner(p.id, r.id));
			Effects.apply(w, new AddCore(p.id, r.id));
			resettle(p, r.people);
			w.log(new Event.Settled(w.now(), r.id, p.id));
			return true;
		}
		return false;
	}

	/**
	 * The existing shares are multiplied by 0.4, rounded down; the remainder goes to the settlers'
	 * people.
	 */
	static void resettle(Province p, int settlers) {
		int kept = 0;
		for (int people = 0; people < WorldTuning.PEOPLES; people++) {
			p.peoples[people] = (int) (p.peoples[people] * ProvincesTuning.SETTLE_SHARE_KEPT);
			kept += p.peoples[people];
		}
		p.peoples[settlers] += WorldTuning.SHARE_TOTAL - kept;
	}

	/**
	 * Act 7 (spec 16 item 11): raises the fort of the highest-prosperity province that may be
	 * fortified, if affordable. The sum of the realm's fort levels may not exceed the number of
	 * provinces it owns.
	 */
	public static boolean fortify(World w, Realm r) {
		Province best = null;
		int forts = 0;
		int provinces = 0;
		for (Province p : w.provinces) {
			if (p.owner != r.id) {
				continue;
			}
			forts += p.fort;
			provinces++;
			if (p.fort < fortLimit(w, r, p) && (best == null || p.prosperity > best.prosperity)) {
				best = p;
			}
		}
		if (best == null || forts >= provinces) {
			return false;
		}
		int cost = ProvincesTuning.FORTIFY_COST * (best.fort + 1);
		if (r.treasury < cost + ProvincesTuning.FORTIFY_RESERVE) {
			return false;
		}
		r.treasury -= cost;
		best.fort++;
		w.log(new Event.Fortified(w.now(), r.id, best.id));
		return true;
	}

	/**
	 * How high the realm may fortify a province: the capital to 2 (a CITY's to 3), a threatened
	 * border to 2.
	 */
	private static int fortLimit(World w, Realm r, Province p) {
		if (p.id == r.capital) {
			return r.kind == RealmKind.CITY ? ProvincesTuning.FORTIFY_MAX_CITY_FORT : ProvincesTuning.FORTIFY_MAX_FORT;
		}
		return threatened(w, r, p) ? ProvincesTuning.FORTIFY_MAX_FORT : 0;
	}

	/**
	 * Adjacent to an unowned or horde-owned province, or to one whose owner's opinion of this realm
	 * is below 0.
	 */
	public static boolean threatened(World w, Realm r, Province p) {
		for (int n : p.neighbors) {
			Realm owner = w.realm(w.provinces[n].owner);
			if (owner == null || owner.kind == RealmKind.HORDE
					|| (owner.id != r.id && Opinion.of(w, owner.id, r.id) < ProvincesTuning.FORTIFY_HOSTILE_OPINION)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Act 8: develops the highest-prosperity province below its cap with devastation under 10, if
	 * affordable.
	 */
	static boolean develop(World w, Realm r) {
		Province best = null;
		for (Province p : w.provinces) {
			if (p.owner == r.id && p.prosperity < p.terrain.cap()
					&& p.devastation < ProvincesTuning.DEVELOP_MAX_DEVASTATION
					&& (best == null || p.prosperity > best.prosperity)) {
				best = p;
			}
		}
		if (best == null) {
			return false;
		}
		int cost = ProvincesTuning.DEVELOP_COST * best.prosperity;
		if (r.treasury < cost + ProvincesTuning.DEVELOP_RESERVE) {
			return false;
		}
		r.treasury -= cost;
		best.addProsperity(1);
		w.log(new Event.Developed(w.now(), r.id, best.id));
		return true;
	}
}
