package lore.strategic.kernel;

import lore.strategic.model.Event;
import lore.strategic.model.World;

/** Reacts to an event of one type, immediately after it is logged. */
public interface Listener<E extends Event> {
	void on(World w, E event);
}
