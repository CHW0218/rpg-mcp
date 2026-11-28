package lore.strategic.diplomacy;

import java.util.Iterator;
import lore.strategic.model.OpinionMod;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** The monthly upkeep of opinion modifiers, truces and claims (spec 4 step 4). */
public final class Opinion {
	private Opinion() {
	}

	/** Decays modifiers and removes expired truces and claims. */
	public static void monthly(World w) {
		for (Realm r : w.living()) {
			decay(r);
			r.truces.values().removeIf(end -> end <= w.month);
			r.claims.values().removeIf(c -> c.expires() != World.NONE && c.expires() <= w.month);
			r.throneClaims.values().removeIf(end -> end <= w.month);
		}
	}

	private static void decay(Realm r) {
		Iterator<OpinionMod> it = r.modifiers.iterator();
		while (it.hasNext()) {
			OpinionMod m = it.next();
			double step = m.kind.decay();
			m.value = m.value > 0 ? Math.max(0, m.value - step) : Math.min(0, m.value + step);
			if (m.value == 0) {
				it.remove();
			}
		}
	}
}
