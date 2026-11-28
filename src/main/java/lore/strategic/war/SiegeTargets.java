package lore.strategic.war;

import lore.strategic.kernel.Relations;
import lore.strategic.model.Army;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.War;
import lore.strategic.model.World;

/** Rule 4 of spec 8.1: the province an army marches on to besiege. */
final class SiegeTargets {
	private SiegeTargets() {
	}

	/**
	 * A horde stays in a province it can besiege; otherwise it goes to the highest-prosperity
	 * adjacent province not owned by a horde (ties: lowest id).
	 */
	static int forHorde(World w, Army a, Realm horde) {
		Province here = w.provinces[a.province];
		if (Relations.hostile(w, horde.id, here.controller)) {
			return here.id;
		}
		Province best = null;
		for (int n : here.neighbors) {
			Province p = w.provinces[n];
			Realm owner = w.realm(p.owner);
			boolean hordeLand = owner != null && owner.kind == RealmKind.HORDE;
			if (!hordeLand && (best == null || p.prosperity > best.prosperity)) {
				best = p;
			}
		}
		return best == null ? World.NONE : best.id;
	}

	/**
	 * In a War, a province of the other side; failing that, the nearest province a horde or rebels
	 * hold or besiege.
	 */
	static int forRealm(World w, Army a, Realm r) {
		int target = inWars(w, a, r);
		return target != World.NONE ? target : againstHordesAndRebels(w, a, r);
	}

	/**
	 * A province owned by the other side of one of the realm's wars and not controlled by this
	 * side: target provinces first, then the nearest, then the lower fort, then the lowest id.
	 */
	private static int inWars(World w, Army a, Realm r) {
		Province best = null;
		boolean bestIsTarget = false;
		for (War war : w.wars) {
			if (!war.involves(r.id)) {
				continue;
			}
			for (Province p : w.provinces) {
				if (!war.opposed(r.id, p.owner) || war.sameSide(r.id, p.controller)) {
					continue;
				}
				boolean target = war.targets.contains(p.id);
				if (best == null || better(a, p, target, best, bestIsTarget)) {
					best = p;
					bestIsTarget = target;
				}
			}
		}
		return best == null ? World.NONE : best.id;
	}

	private static boolean better(Army a, Province p, boolean target, Province best, boolean bestIsTarget) {
		if (target != bestIsTarget) {
			return target;
		}
		int distance = Grid.distance(a.province, p.id);
		int bestDistance = Grid.distance(a.province, best.id);
		if (distance != bestDistance) {
			return distance < bestDistance;
		}
		if (p.fort != best.fort) {
			return p.fort < best.fort;
		}
		return p.id < best.id;
	}

	/**
	 * The nearest province that a hostile horde or rebel realm controls or besieges (ties: lowest
	 * id).
	 */
	private static int againstHordesAndRebels(World w, Army a, Realm r) {
		int best = World.NONE;
		for (Province p : w.provinces) {
			boolean held = Relations.hordeOrRebels(w, p.controller) && Relations.ordersAgainst(w, r, p.controller);
			boolean besieged = rebelsAtHome(w, r, p) || (p.siege != null && Relations.hordeOrRebels(w, p.siege.besieger)
					&& Relations.ordersAgainst(w, r, p.siege.besieger));
			if ((held || besieged)
					&& (best == World.NONE || Grid.distance(a.province, p.id) < Grid.distance(a.province, best))) {
				best = p.id;
			}
		}
		return best;
	}

	/**
	 * True if rebels hostile to the realm stand in the province they rose in. Rebels besiege that
	 * province (spec 6.2) even while they are too few for the siege to progress, so it counts as
	 * besieged when armies choose where to go.
	 */
	static boolean rebelsAtHome(World w, Realm r, Province p) {
		for (Army a : w.armiesAt(p.id)) {
			Realm owner = w.realm(a.realm);
			if (owner.rebellion != null && owner.rebellion.home == p.id && Relations.hostile(w, r.id, owner.id)) {
				return true;
			}
		}
		return false;
	}
}
