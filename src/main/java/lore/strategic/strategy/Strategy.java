package lore.strategic.strategy;

import java.util.List;
import lore.strategic.kernel.RealmAct;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.shared.Armies;

/** Tick step 5: each living realm takes at most one strategic act (spec 7). */
final class Strategy {
	private Strategy() {
	}

	/**
	 * Each living realm takes the first act, in ascending order, whose condition holds; after it,
	 * the best general leads the largest army.
	 */
	static void monthly(World w, List<RealmAct> acts) {
		for (Realm r : w.living()) {
			if (!r.alive) {
				continue;
			}
			for (RealmAct act : acts) {
				if (act.attempt(w, r)) {
					Armies.lead(w, r);
					break;
				}
			}
		}
	}
}
