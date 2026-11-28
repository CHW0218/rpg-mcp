package lore.strategic.kernel;

import java.util.List;
import java.util.Map;
import lore.strategic.model.Event;
import lore.strategic.model.World;

/** The month as the modules registered it (spec 4), with the yearly step at each Month 1. */
public final class Schedule {
	private final Map<Phase, List<Step>> monthly;
	private final Map<YearPhase, List<Step>> yearly;
	private final Map<Class<?>, List<Listener<?>>> listeners;

	public Schedule(Registry r) {
		this.monthly = r.monthly;
		this.yearly = r.yearly;
		this.listeners = r.listeners;
	}

	/**
	 * CALENDAR advances the month and, at each Month 1 except month 0, runs the yearly phases in
	 * order; then every monthly phase runs its steps in the order registered. The first month of a
	 * run sets the log's listener to this schedule's listeners.
	 */
	public void month(World w) {
		if (w.month == World.NONE) {
			w.log.listener = e -> logged(w, e);
		}
		w.month++;
		if (w.month > 0 && w.monthOfYear() == 1) {
			for (YearPhase phase : YearPhase.values()) {
				run(yearly.getOrDefault(phase, List.of()), w);
			}
		}
		for (Phase phase : Phase.values()) {
			run(monthly.getOrDefault(phase, List.of()), w);
		}
	}

	private static void run(List<Step> steps, World w) {
		for (Step step : steps) {
			step.run(w);
		}
	}

	/** Calls the listeners for the event's type in the order they were registered. */
	@SuppressWarnings("unchecked")
	private <E extends Event> void logged(World w, E event) {
		for (Listener<?> listener : listeners.getOrDefault(event.getClass(), List.of())) {
			((Listener<E>) listener).on(w, event);
		}
	}
}
