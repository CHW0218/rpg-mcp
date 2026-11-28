package lore.strategic.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import lore.strategic.Simulation;
import lore.strategic.gen.WorldGen;
import lore.strategic.model.ComponentKey;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Spec a.3: a module's component on a record keeps its value through a run. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ComponentsTest {
	private static final int YEARS = 200;

	/** A module that declares two keys and registers nothing else. */
	private static final class Marks implements Module {
		ComponentKey<String> mark;
		ComponentKey<String> unused;

		@Override
		public String name() {
			return "marks";
		}

		@Override
		public void install(Registry r) {
			mark = new ComponentKey<>(String.class);
			unused = new ComponentKey<>(String.class);
		}
	}

	@Test
	void aValueSetOnAProvinceIsReadBackAfterTwoHundredYears() {
		Marks marks = new Marks();
		marks.install(new Registry());
		World w = WorldGen.generate(1, World.NONE);
		Province p = w.provinces[0];
		p.components.set(marks.mark, "marked");
		Schedule schedule = Simulation.schedule();
		for (int month = 0; month < YEARS * WorldTuning.MONTHS_PER_YEAR; month++) {
			schedule.month(w);
		}
		assertEquals(YEARS * WorldTuning.MONTHS_PER_YEAR - 1, w.month);
		assertEquals("marked", p.components.get(marks.mark));
		assertNull(p.components.get(marks.unused));
	}
}
