package lore.strategic.gen;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Dice;
import lore.strategic.model.Good;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Terrain;
import lore.strategic.model.World;

/** World generation steps 1 to 4 (spec 3): fields, terrain, prosperity and goods. */
final class Landscape {
	private Landscape() {
	}

	static void shape(World w) {
		double[] elevation = uniformField(w.dice);
		double[] moisture = uniformField(w.dice);
		elevation = percentiles(smooth(elevation));
		moisture = percentiles(smooth(moisture));
		for (Province p : w.provinces) {
			p.terrain = terrain(elevation[p.id], moisture[p.id]);
		}
		for (Province p : w.provinces) {
			int roll = w.dice.d(WorldTuning.PROSPERITY_DIE) - WorldTuning.PROSPERITY_DIE_OFFSET;
			p.prosperity = Math.clamp(p.terrain.baseProsperity() + roll, WorldTuning.PROSPERITY_MIN, p.terrain.cap());
		}
		for (Province p : w.provinces) {
			p.good = good(w.dice, p.terrain);
		}
	}

	private static double[] uniformField(Dice dice) {
		double[] field = new double[Grid.SIZE];
		for (int i = 0; i < field.length; i++) {
			field[i] = dice.uniform();
		}
		return field;
	}

	/** Each pass: new = (old + mean of neighbours' old) / 2. */
	private static double[] smooth(double[] field) {
		double[] current = field;
		for (int pass = 0; pass < WorldTuning.SMOOTH_PASSES; pass++) {
			double[] next = new double[current.length];
			for (int i = 0; i < current.length; i++) {
				int[] neighbors = Grid.neighbors(i);
				double sum = 0;
				for (int n : neighbors) {
					sum += current[n];
				}
				next[i] = (current[i] + sum / neighbors.length) / WorldTuning.HALF;
			}
			current = next;
		}
		return current;
	}

	/** Replaces each value by its rank divided by the count (ties by id). */
	private static double[] percentiles(double[] field) {
		Integer[] ids = new Integer[field.length];
		for (int i = 0; i < ids.length; i++) {
			ids[i] = i;
		}
		Arrays.sort(ids, Comparator.<Integer> comparingDouble(i -> field[i]).thenComparingInt(i -> i));
		double[] out = new double[field.length];
		for (int rank = 0; rank < ids.length; rank++) {
			out[ids[rank]] = (double) rank / ids.length;
		}
		return out;
	}

	private static Terrain terrain(double elevation, double moisture) {
		if (elevation >= WorldTuning.MOUNTAIN_ELEVATION) {
			return Terrain.MOUNTAINS;
		}
		if (elevation >= WorldTuning.HILL_ELEVATION) {
			return Terrain.HILLS;
		}
		if (moisture >= WorldTuning.WET_MOISTURE) {
			return elevation < WorldTuning.MARSH_ELEVATION ? Terrain.MARSH : Terrain.FOREST;
		}
		return Terrain.PLAINS;
	}

	/** A weighted pick among the terrain's goods. */
	private static Good good(Dice dice, Terrain terrain) {
		List<Good> goods = switch (terrain) {
		case PLAINS -> List.of(Good.GRAIN, Good.LIVESTOCK, Good.CLOTH, Good.WINE);
		case HILLS -> List.of(Good.LIVESTOCK, Good.WINE, Good.IRON, Good.SALT);
		case FOREST -> List.of(Good.TIMBER, Good.REAGENTS, Good.LIVESTOCK);
		case MARSH -> List.of(Good.SALT, Good.REAGENTS);
		case MOUNTAINS -> List.of(Good.IRON, Good.SALT, Good.REAGENTS);
		};
		int[] weights = switch (terrain) {
		case PLAINS -> WorldTuning.GOODS_PLAINS;
		case HILLS -> WorldTuning.GOODS_HILLS;
		case FOREST -> WorldTuning.GOODS_FOREST;
		case MARSH -> WorldTuning.GOODS_MARSH;
		case MOUNTAINS -> WorldTuning.GOODS_MOUNTAINS;
		};
		int roll = dice.d(Arrays.stream(weights).sum());
		int index = 0;
		while (roll > weights[index]) {
			roll -= weights[index];
			index++;
		}
		return goods.get(index);
	}
}
