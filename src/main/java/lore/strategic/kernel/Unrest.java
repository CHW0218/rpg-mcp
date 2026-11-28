package lore.strategic.kernel;

import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Unrest added by events and sacks (spec 17.3). */
public final class Unrest {
	private Unrest() {
	}

	/** Adds unrest from an event or a sack, where the province carries unrest at all. */
	public static void add(World w, Province p, double amount) {
		Realm owner = w.realm(p.owner);
		if (owner != null && owner.kind.landed()) {
			p.unrest = Math.clamp(p.unrest + amount, 0, WorldTuning.UNREST_MAX);
		}
	}
}
