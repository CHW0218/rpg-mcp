package lore.strategic.shared;

import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/** Army sizes, removal and leadership (spec 2.5, 7.2, 7.3, 9.2). */
public final class Armies {
	private Armies() {
	}

	/** Total size of the realm's own armies. */
	public static int total(World w, int realm) {
		int men = 0;
		for (Army a : w.armies) {
			if (a.realm == realm) {
				men += a.size;
			}
		}
		return men;
	}

	/** The largest army in the list (ties: lowest id), or null if it is empty. */
	public static Army largest(List<Army> armies) {
		Army best = null;
		for (Army a : armies) {
			if (best == null || a.size > best.size) {
				best = a;
			}
		}
		return best;
	}

	public static void lose(World w, Army a, int men) {
		resize(w, a, a.size - men);
	}

	/** Sets an army's size; an army below 100, or a company below 200, is removed. */
	public static void resize(World w, Army a, int size) {
		a.size = Math.max(size, 0);
		Realm r = w.realm(a.realm);
		int minimum = r.company != null ? WorldTuning.COMPANY_MIN_SIZE : WorldTuning.MIN_ARMY;
		if (a.size < minimum) {
			Changes.removeArmy(w, a);
		}
	}

	/** After any act: the best general (highest mil) leads the largest army (spec 7.2). */
	public static void lead(World w, Realm r) {
		Army largest = largest(w.armiesOf(r.id));
		Person best = null;
		for (int id : r.generals) {
			Person g = w.person(id);
			if (best == null || g.mil > best.mil) {
				best = g;
			}
		}
		if (largest == null || best == null) {
			return;
		}
		unlead(w, best.id);
		largest.leader = best.id;
	}

	/** Takes a person out of command of every army. */
	public static void unlead(World w, int person) {
		for (Army a : w.armies) {
			if (a.leader == person) {
				a.leader = World.NONE;
			}
		}
	}
}
