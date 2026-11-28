package lore.strategic.kernel;

import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.World;

/** Where realms touch: adjacency and distance to a realm's land. */
public final class Borders {
	private Borders() {
	}

	/**
	 * Steps from a province to the nearest province the realm owns; a very large number if it owns
	 * none.
	 */
	public static int distanceToLand(World w, int realm, int province) {
		int best = Integer.MAX_VALUE;
		for (Province p : w.provinces) {
			if (p.owner == realm) {
				best = Math.min(best, Grid.distance(p.id, province));
			}
		}
		return best;
	}

	/** True if the realm owns a province adjacent to the given one. */
	public static boolean adjacentTo(World w, int realm, int province) {
		for (int n : w.provinces[province].neighbors) {
			if (w.provinces[n].owner == realm) {
				return true;
			}
		}
		return false;
	}

	/** True if realm a owns a province adjacent to one that realm b owns. */
	public static boolean adjacent(World w, int a, int b) {
		return within(w, a, b, 1);
	}

	/** True if realm b owns a province within the given number of steps of realm a's land. */
	public static boolean within(World w, int a, int b, int steps) {
		for (Province p : w.provinces) {
			if (p.owner == b && distanceToLand(w, a, p.id) <= steps) {
				return true;
			}
		}
		return false;
	}
}
