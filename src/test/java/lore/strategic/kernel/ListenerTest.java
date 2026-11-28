package lore.strategic.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Event;
import lore.strategic.model.SeededDice;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;

/** Spec a.2: a listener hears each event of its type once, immediately, in module order. */
class ListenerTest {
	private static final int MONTHS = 12;

	/** Logs a plague and a decline in province 0 each month. */
	private static final class Source implements Module {
		@Override
		public String name() {
			return "source";
		}

		@Override
		public void install(Registry r) {
			r.monthly(Phase.PROVINCES, w -> {
				w.log(new Event.Plague(w.now(), 0));
				w.log(new Event.Declined(w.now(), 0));
			});
		}
	}

	/** Records its name and the event's month for each plague it hears. */
	private record Hearer(String name, List<String> heard) implements Module {
		@Override
		public void install(Registry r) {
			r.on(Event.Plague.class, (w, e) -> heard.add(name + " " + e.month()));
		}
	}

	@Test
	void eachPlagueIsHeardOnceByEachListenerInModuleOrder() {
		List<String> heard = new ArrayList<>();
		Registry r = new Registry();
		for (Module m : List.of(new Source(), new Hearer("first", heard), new Hearer("second", heard))) {
			m.install(r);
		}
		World w = new World(1, new SeededDice(1), World.NONE);
		Schedule schedule = new Schedule(r);
		for (int month = 0; month < MONTHS; month++) {
			schedule.month(w);
		}
		List<String> expected = new ArrayList<>();
		for (int month = 0; month < MONTHS; month++) {
			expected.add("first " + month);
			expected.add("second " + month);
		}
		assertEquals(expected, heard);
		assertEquals(2 * MONTHS, w.log.size());
	}
}
