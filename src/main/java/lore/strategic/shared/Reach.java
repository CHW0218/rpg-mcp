package lore.strategic.shared;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/** Distance from the capital and what it does to a province's yield (spec 17.1). */
public final class Reach {
	private Reach() {
	}

	/** reach = max(0.5, 1 - 0.06 x dist) (stage 1 spec b.9 item 1). */
	public static double of(int dist) {
		return Math.max(WorldTuning.REACH_MIN, 1 - WorldTuning.REACH_PER_STEP * dist);
	}

	/** dist(p) for a province's owner; 0 if it has no owner or its owner has no capital. */
	public static int dist(World w, Province p) {
		Realm owner = w.realm(p.owner);
		return owner == null ? 0 : distances(w, owner)[p.id];
	}

	/**
	 * dist(p) for every province the realm owns, by province id (0 elsewhere): the steps from the
	 * capital through provinces the realm owns, or for a province not connected that way the
	 * shortest path through any provinces plus 2. A realm with no capital has no reach and every
	 * dist is 0.
	 */
	public static int[] distances(World w, Realm r) {
		int[] dist = new int[Grid.SIZE];
		if (r.capital == World.NONE) {
			return dist;
		}
		Arrays.fill(dist, World.NONE);
		Deque<Integer> queue = new ArrayDeque<>();
		dist[r.capital] = 0;
		queue.add(r.capital);
		while (!queue.isEmpty()) {
			int at = queue.poll();
			for (int n : w.provinces[at].neighbors) {
				if (dist[n] == World.NONE && w.provinces[n].owner == r.id) {
					dist[n] = dist[at] + 1;
					queue.add(n);
				}
			}
		}
		for (Province p : w.provinces) {
			if (p.owner != r.id) {
				dist[p.id] = 0;
			} else if (dist[p.id] == World.NONE) {
				dist[p.id] = Grid.distance(r.capital, p.id) + WorldTuning.DETACHED_DISTANCE;
			}
		}
		return dist;
	}
}
