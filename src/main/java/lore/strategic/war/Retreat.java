package lore.strategic.war;

import lore.strategic.kernel.Effects;
import lore.strategic.kernel.Relations;
import lore.strategic.kernel.RemoveArmy;
import lore.strategic.model.Army;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** The retreat of a beaten army (spec 8.2). */
public final class Retreat {
	private Retreat() {
	}

	/**
	 * One step to the adjacent province the army's side controls nearest its capital (ties: lowest
	 * id), else to the lowest-id adjacent province with no hostile army, else the army is
	 * destroyed.
	 */
	public static void retreat(World w, Army a) {
		int to = friendlyGround(w, a);
		if (to == World.NONE) {
			to = openGround(w, a);
		}
		if (to == World.NONE) {
			Effects.apply(w, new RemoveArmy(a));
			return;
		}
		w.moveArmy(a, to);
		a.clearOrders();
	}

	private static int friendlyGround(World w, Army a) {
		int acting = Relations.acting(w, a);
		Realm r = w.realm(acting);
		int capital = r == null ? World.NONE : r.capital;
		int best = World.NONE;
		int bestDistance = Integer.MAX_VALUE;
		for (int n : w.provinces[a.province].neighbors) {
			Province p = w.provinces[n];
			if (!Relations.friendly(w, acting, p.controller)) {
				continue;
			}
			int distance = capital == World.NONE ? 0 : Grid.distance(n, capital);
			if (distance < bestDistance) {
				best = n;
				bestDistance = distance;
			}
		}
		return best;
	}

	private static int openGround(World w, Army a) {
		for (int n : w.provinces[a.province].neighbors) {
			boolean open = true;
			for (Army other : w.armiesAt(n)) {
				open &= !Relations.hostile(w, a, other);
			}
			if (open) {
				return n;
			}
		}
		return World.NONE;
	}
}
