package lore.strategic.gen;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Terrain;
import lore.strategic.model.World;

/** World generation steps 5 to 7 (spec 3): homeland seeds, wild land and who lives where. */
final class Homelands {
	private Homelands() {
	}

	static void settle(World w) {
		int[] seeds = seeds(w);
		for (Province p : w.provinces) {
			if (wild(p, seeds)) {
				p.peoples[WorldTuning.WILD_PEOPLE] = WorldTuning.SHARE_TOTAL;
				p.devastation = WorldTuning.WILD_DEVASTATION;
			} else {
				populate(p, seeds);
			}
		}
	}

	/**
	 * One seed for each people that has kingdoms, over land that is neither mountains nor marsh.
	 */
	private static int[] seeds(World w) {
		List<Integer> candidates = new ArrayList<>();
		for (Province p : w.provinces) {
			if (!p.terrain.rough()) {
				candidates.add(p.id);
			}
		}
		return Sampling.farthestPoints(candidates, WorldTuning.WILD_PEOPLE, w.dice.pick(candidates));
	}

	private static boolean wild(Province p, int[] seeds) {
		if (p.terrain.rough()) {
			return true;
		}
		int nearest = Integer.MAX_VALUE;
		for (int seed : seeds) {
			nearest = Math.min(nearest, Grid.distance(p.id, seed));
		}
		return p.terrain == Terrain.FOREST && nearest >= WorldTuning.WILD_FOREST_DISTANCE;
	}

	/**
	 * The nearest seed's people is the majority; a second seed at most 1 farther gives a 75/25
	 * split.
	 */
	private static void populate(Province p, int[] seeds) {
		int first = World.NONE;
		int second = World.NONE;
		for (int people = 0; people < seeds.length; people++) {
			int d = Grid.distance(p.id, seeds[people]);
			if (first == World.NONE || d < Grid.distance(p.id, seeds[first])) {
				second = first;
				first = people;
			} else if (second == World.NONE || d < Grid.distance(p.id, seeds[second])) {
				second = people;
			}
		}
		int nearest = Grid.distance(p.id, seeds[first]);
		if (second != World.NONE && Grid.distance(p.id, seeds[second]) <= nearest + WorldTuning.MIXED_DISTANCE) {
			p.peoples[first] = WorldTuning.MAJOR_SHARE;
			p.peoples[second] = WorldTuning.MINOR_SHARE;
		} else {
			p.peoples[first] = WorldTuning.SHARE_TOTAL;
		}
	}
}
