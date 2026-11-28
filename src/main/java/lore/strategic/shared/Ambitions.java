package lore.strategic.shared;

import lore.strategic.model.Ambition;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/** Choosing a realm's ambition (spec 3 step 10, 11.6). */
public final class Ambitions {
	private Ambitions() {
	}

	public static void chooseAll(World w) {
		for (Realm r : w.landed()) {
			r.ambition = choose(w, r);
		}
	}

	public static Ambition choose(World w, Realm r) {
		if (r.kind == RealmKind.CITY) {
			return Ambition.PROSPER;
		}
		int kin = 0;
		for (Province p : w.provinces) {
			if (kinAbroad(w, r, p)) {
				kin++;
			}
		}
		if (kin >= WorldTuning.UNITE_MIN_PROVINCES) {
			return Ambition.UNITE;
		}
		for (Province p : w.provinces) {
			boolean lostCore = p.cores.contains(r.id) && p.owner != r.id;
			boolean openNeighbour = p.owner == World.NONE && !p.wild() && Borders.adjacentTo(w, r.id, p.id);
			if (lostCore || openNeighbour) {
				return Ambition.RECLAIM;
			}
		}
		return Ambition.EXPAND;
	}

	/**
	 * A province of the realm's people, owned by another realm, within 2 steps of the realm's
	 * border.
	 */
	public static boolean kinAbroad(World w, Realm r, Province p) {
		return p.owner != World.NONE && p.owner != r.id && p.majority() == r.people
				&& Borders.distanceToLand(w, r.id, p.id) <= WorldTuning.UNITE_RANGE;
	}
}
