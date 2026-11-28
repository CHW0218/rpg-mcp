package lore.bridge;

import java.util.Map;
import java.util.WeakHashMap;
import lore.ground.Ground;
import lore.ground.Route;
import lore.strategic.model.Season;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.session.GameTime;
import se.hirt.mcp.rpg.world.WorldService;

/**
 * What the season does to the roads and the market, and what it means, in one line for `now` (code
 * design stage 10, sections 4 and 6).
 */
final class Seasons {
	/** Food and lodging, by Season from winter. */
	static final double[] FOOD = {1.2, 1, 1, 0.9};
	private static final String[] MEANS = {"winter: roads a day longer, food dearer, few wars begin",
			"spring: roads clear again, and most wars begin now", "summer: roads and prices as usual",
			"autumn: food cheaper after the harvest, more bandits on the roads"};

	/** Winter's road days of each world held, read under the database lock. */
	private static final Map<World, int[][]> WINTER_ROADS = new WeakHashMap<>();

	private Seasons() {
	}

	static String means(World w) {
		return MEANS[w.season().ordinal()];
	}

	/** A road's days this month: in winter one more, two where either end is mountains. */
	static int days(World w, int a, int b) {
		return w.provinces[a].terrain.roadDays(w.provinces[b].terrain, w.season());
	}

	/**
	 * Road days between every two provinces this month: in winter by winter's legs, else the
	 * world's own {@code plain} days.
	 */
	static int[][] roads(World w, int[][] plain) {
		return w.season() != Season.WINTER ? plain
				: WINTER_ROADS.computeIfAbsent(w, x -> Ground.days(x, (a, b) -> days(x, a, b)));
	}

	/** The engine's roads, at this month's days. */
	static void roads(Tx tx, long cid, World w) {
		Map<String, Long> bound = WorldSync.bound(tx, cid);
		for (Route r : Ground.routes(w)) {
			WorldService.connect(tx, cid, WorldSync.end(bound, r.from()), WorldSync.end(bound, r.to()), "ROAD", null,
					days(w, r.from(), r.to()) * GameTime.MINUTES_PER_DAY, null, null);
		}
	}
}
