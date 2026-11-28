package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import lore.strategic.model.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Spec 0: the same seed and options give a byte-identical log. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class DeterminismTest {
	private static final int YEARS = 60;

	@Test
	void oneSeedRunTwiceGivesTheSameHash() {
		String first = Simulation.run(1, YEARS, World.NONE).log.hash();
		String second = Simulation.run(1, YEARS, World.NONE).log.hash();
		assertEquals(first, second);
	}

	@Test
	void twoSeedsDiffer() {
		String one = Simulation.run(1, YEARS, World.NONE).log.hash();
		String two = Simulation.run(2, YEARS, World.NONE).log.hash();
		assertNotEquals(one, two);
	}

	@Test
	void theCrisisOptionIsPartOfTheRun() {
		String plain = Simulation.run(1, YEARS, World.NONE).log.hash();
		String crisis = Simulation.run(1, YEARS, YEARS / 2).log.hash();
		assertNotEquals(plain, crisis);
		assertEquals(crisis, Simulation.run(1, YEARS, YEARS / 2).log.hash());
	}
}
