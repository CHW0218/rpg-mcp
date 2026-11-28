package lore.strategic.war;

import java.util.ArrayList;
import lore.strategic.model.Army;
import lore.strategic.model.Grid;
import lore.strategic.model.World;

/** Tick step 6, second half (spec 8.1): armies with orders advance along the shortest path. */
public final class Movement {
	private Movement() {
	}

	/** One step a month; entering mountains or marsh takes two. Orders end on arrival. */
	public static void monthly(World w) {
		for (Army a : new ArrayList<>(w.armies)) {
			if (!a.hasOrders()) {
				continue;
			}
			if (a.province == a.destination) {
				a.clearOrders();
				continue;
			}
			int next = Grid.nextStep(a.province, a.destination);
			if (a.monthsLeft == 0) {
				a.monthsLeft = w.provinces[next].terrain.moveMonths();
			}
			a.monthsLeft--;
			if (a.monthsLeft == 0) {
				w.moveArmy(a, next);
				if (a.province == a.destination) {
					a.clearOrders();
				}
			}
		}
	}
}
