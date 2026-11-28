package lore.strategic.shared;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** The provinces a realm owns, and moving its capital (spec 8.5). */
public final class Realms {
	private Realms() {
	}

	/** The provinces a realm owns, ascending id. */
	public static List<Province> owned(World w, int realm) {
		List<Province> out = new ArrayList<>();
		for (Province p : w.provinces) {
			if (p.owner == realm) {
				out.add(p);
			}
		}
		return out;
	}

	public static int totalProsperity(World w, int realm) {
		int sum = 0;
		for (Province p : w.provinces) {
			if (p.owner == realm) {
				sum += p.prosperity;
			}
		}
		return sum;
	}

	/**
	 * A realm that lost its capital moves it to its highest-prosperity province (ties: lowest id).
	 */
	public static void fixCapital(World w, Realm r) {
		if (!r.alive || !r.kind.landed() || (r.capital != World.NONE && w.provinces[r.capital].owner == r.id)) {
			return;
		}
		Province best = null;
		for (Province p : w.provinces) {
			if (p.owner == r.id && (best == null || p.prosperity > best.prosperity)) {
				best = p;
			}
		}
		if (best != null) {
			r.capital = best.id;
		}
	}
}
