package lore.strategic.war;

import java.util.ArrayList;
import lore.strategic.model.Army;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import lore.strategic.shared.Relations;

/** Tick step 6, first half (spec 8.1): armies with no orders choose a destination. */
public final class ArmyOrders {
	private ArmyOrders() {
	}

	public static void monthly(World w) {
		for (Army a : new ArrayList<>(w.armies)) {
			if (a.hasOrders()) {
				continue;
			}
			int destination = destination(w, a);
			if (destination != World.NONE && destination != a.province) {
				a.orderTo(destination);
			}
		}
	}

	/** Where the army should go, or NONE (or its own province) to stay. */
	static int destination(World w, Army a) {
		Realm r = w.realm(a.realm);
		return switch (r.kind) {
		case REBELS -> r.rebellion.home;
		case HORDE -> fieldOrders(w, a, r);
		case COMPANY -> switch (r.company.state) {
		case IDLE -> World.NONE;
		case RECLAIM, HOLD -> r.company.target;
		case WAR -> landedOrders(w, a, w.realm(r.company.employer));
		};
		case KINGDOM, CITY -> landedOrders(w, a, r);
		};
	}

	/** Armies of realms at peace stay in the capital; the others follow the rules. */
	private static int landedOrders(World w, Army a, Realm r) {
		if (r == null || !r.alive) {
			return World.NONE;
		}
		return Relations.engaged(w, r) ? fieldOrders(w, a, r) : r.capital;
	}

	/** The first matching rule of spec 8.1, for an army acting for realm r. */
	private static int fieldOrders(World w, Army a, Realm r) {
		boolean horde = r.kind == RealmKind.HORDE;
		if (!horde && outmatched(w, a, r)) {
			return r.capital;
		}
		int relief = relief(w, a, r);
		if (relief != World.NONE) {
			return relief;
		}
		int prey = prey(w, a, r);
		if (prey != World.NONE) {
			return prey;
		}
		int siege = horde ? SiegeTargets.forHorde(w, a, r) : SiegeTargets.forRealm(w, a, r);
		return siege != World.NONE ? siege : r.capital;
	}

	/**
	 * Rule 1: a hostile army here or next door is more than 1.25 x this army's size, and this army
	 * is not in a fortified province its side controls.
	 */
	private static boolean outmatched(World w, Army a, Realm r) {
		Province here = w.provinces[a.province];
		if (here.fort > 0 && Relations.friendly(w, r.id, here.controller)) {
			return false;
		}
		if (largerEnemyAt(w, a, a.province)) {
			return true;
		}
		for (int n : here.neighbors) {
			if (largerEnemyAt(w, a, n)) {
				return true;
			}
		}
		return false;
	}

	private static boolean largerEnemyAt(World w, Army a, int province) {
		for (Army other : w.armiesAt(province)) {
			if (other.size > WarTuning.RETREAT_RATIO * a.size && Relations.hostile(w, a, other)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Rule 2: the nearest province of the army's own side that is besieged or occupied by a hostile
	 * realm, where the hostile force is below 0.9 x this army's size.
	 */
	private static int relief(World w, Army a, Realm r) {
		int best = World.NONE;
		for (Province p : w.provinces) {
			if (!Relations.friendly(w, r.id, p.owner)) {
				continue;
			}
			boolean besieged = SiegeTargets.rebelsAtHome(w, r, p)
					|| (p.siege != null && Relations.ordersAgainst(w, r, p.siege.besieger));
			boolean occupied = p.occupied() && Relations.ordersAgainst(w, r, p.controller);
			if ((besieged || occupied) && hostileForce(w, a, p.id) < WarTuning.RELIEVE_RATIO * a.size
					&& (best == World.NONE || Grid.distance(a.province, p.id) < Grid.distance(a.province, best))) {
				best = p.id;
			}
		}
		return best;
	}

	private static int hostileForce(World w, Army a, int province) {
		int force = 0;
		for (Army other : w.armiesAt(province)) {
			if (Relations.hostile(w, a, other)) {
				force += other.size;
			}
		}
		return force;
	}

	/**
	 * Rule 3: the province of the nearest hostile army within 2 steps that is below 0.8 x this
	 * army's size.
	 */
	private static int prey(World w, Army a, Realm r) {
		Army best = null;
		for (Army other : w.armies) {
			int distance = Grid.distance(a.province, other.province);
			if (distance <= WarTuning.ATTACK_RANGE && other.size < WarTuning.ATTACK_RATIO * a.size
					&& Relations.ordersAgainst(w, r, Relations.acting(w, other))
					&& (best == null || distance < Grid.distance(a.province, best.province))) {
				best = other;
			}
		}
		return best == null ? World.NONE : best.province;
	}
}
