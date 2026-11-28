package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Realms;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Terrain;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Spec 3 and 5.1: the generated world. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class WorldGenTest {
	private static final int SEEDS = 20;
	private static final double TOLERANCE = 0.05;

	@Test
	void hasFortyEightProvinces() {
		World w = WorldGen.generate(1, World.NONE);
		assertEquals(48, w.provinces.length);
		for (Province p : w.provinces) {
			assertEquals(p.y * 8 + p.x, p.id);
		}
	}

	/**
	 * Hills and mountains are fixed by the percentile thresholds; the plains share varies from seed
	 * to seed with the overlap of the two fields, so the proportions are taken over a batch of
	 * seeds.
	 */
	@Test
	void terrainProportionsAreNearTheTargets() {
		int[] count = new int[Terrain.values().length];
		for (long seed = 1; seed <= SEEDS; seed++) {
			for (Province p : WorldGen.generate(seed, World.NONE).provinces) {
				count[p.terrain.ordinal()]++;
			}
		}
		double total = 48.0 * SEEDS;
		assertEquals(0.42, count[Terrain.PLAINS.ordinal()] / total, TOLERANCE);
		assertEquals(0.20, count[Terrain.HILLS.ordinal()] / total, TOLERANCE);
		assertEquals(0.15, count[Terrain.MOUNTAINS.ordinal()] / total, TOLERANCE);
	}

	@Test
	void everyRealmHasACapitalItOwnsAndAtMostSixProvinces() {
		for (long seed = 1; seed <= SEEDS; seed++) {
			World w = WorldGen.generate(seed, World.NONE);
			assertTrue(!w.landed().isEmpty());
			for (Realm r : w.landed()) {
				assertEquals(r.id, w.provinces[r.capital].owner, "seed " + seed + " realm " + r.id);
				assertTrue(Realms.owned(w, r.id).size() <= 6, "seed " + seed + " realm " + r.id);
			}
		}
	}

	@Test
	void priceRatiosAreAllOneAtMonthZero() {
		World w = WorldGen.generate(1, World.NONE);
		Simulation.schedule().month(w);
		assertEquals(0, w.month);
		for (double ratio : w.priceRatio) {
			assertEquals(1.0, ratio);
		}
	}
}
