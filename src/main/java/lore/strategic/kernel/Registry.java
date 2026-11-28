package lore.strategic.kernel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Event;

/** What the modules declare when they are installed: steps, listeners and acts. */
public final class Registry {
	final Map<Phase, List<Step>> monthly = new EnumMap<>(Phase.class);
	final Map<YearPhase, List<Step>> yearly = new EnumMap<>(YearPhase.class);
	/** Looked up by event class, never iterated. */
	final Map<Class<?>, List<Listener<?>>> listeners = new HashMap<>();
	private final List<RealmAct> acts = new ArrayList<>();

	public void monthly(Phase phase, Step step) {
		monthly.computeIfAbsent(phase, p -> new ArrayList<>()).add(step);
	}

	public void yearly(YearPhase phase, Step step) {
		yearly.computeIfAbsent(phase, p -> new ArrayList<>()).add(step);
	}

	public <E extends Event> void on(Class<E> type, Listener<E> listener) {
		listeners.computeIfAbsent(type, t -> new ArrayList<>()).add(listener);
	}

	public void act(RealmAct act) {
		acts.add(act);
	}

	/** The registered acts in ascending order; acts of equal order in the order registered. */
	public List<RealmAct> acts() {
		List<RealmAct> out = new ArrayList<>(acts);
		out.sort(Comparator.comparingInt(RealmAct::order));
		return out;
	}
}
