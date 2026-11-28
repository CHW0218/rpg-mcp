package lore.strategic.shared;

import lore.strategic.model.Army;
import lore.strategic.model.Realm;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/** Realm and side strength (spec 7). */
public final class Strength {
	private Strength() {
	}

	/** Total army size, counting companies fighting for the realm, plus 0.5 x manpower. */
	public static double of(World w, int realm) {
		Realm r = w.realm(realm);
		if (r == null || !r.alive) {
			return 0;
		}
		double size = 0;
		for (Army a : w.armies) {
			if (Relations.acting(w, a) == realm) {
				size += a.size;
			}
		}
		return size + WorldTuning.MANPOWER_STRENGTH * r.manpower;
	}

	/** A realm's strength plus 0.7 x the strength of each of its allies. */
	public static double withAllies(World w, int realm) {
		double s = of(w, realm);
		Realm r = w.realm(realm);
		if (r != null) {
			for (int ally : r.alliances) {
				s += WorldTuning.ALLY_STRENGTH * of(w, ally);
			}
		}
		return s;
	}

	/** A war side's strength: its leader plus 0.7 x each ally that joined. */
	public static double ofSide(World w, War war, boolean attackerSide) {
		double s = of(w, attackerSide ? war.attacker : war.defender);
		for (int ally : attackerSide ? war.attackerAllies : war.defenderAllies) {
			s += WorldTuning.ALLY_STRENGTH * of(w, ally);
		}
		return s;
	}
}
