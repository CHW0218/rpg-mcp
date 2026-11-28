package lore.strategic.kernel;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Spec a.5: a latch arms below one level, disarms at the other, and holds between them. */
class LatchTest {
	@Test
	void armsBelowArmAtHoldsBetweenAndDisarmsAtDisarmAt() {
		Latch latch = new Latch(10, 20);
		assertFalse(latch.update(15), "unarmed at first, and between the levels it holds");
		assertFalse(latch.update(10), "10 is not below armAt");
		assertTrue(latch.update(9.9));
		assertTrue(latch.update(15), "armed between the levels it holds");
		assertTrue(latch.update(19.9));
		assertFalse(latch.update(20), "disarms at disarmAt");
		assertFalse(latch.update(15), "disarmed between the levels it holds");
	}
}
