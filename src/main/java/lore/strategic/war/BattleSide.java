package lore.strategic.war;

import java.util.List;
import lore.strategic.kernel.Armies;
import lore.strategic.kernel.Relations;
import lore.strategic.model.Army;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Rounding;
import lore.strategic.model.World;

/** One side of a battle: its armies as they stood when the battle began (spec 8.2). */
final class BattleSide {
	final List<Army> armies;
	/** Sizes summed. */
	final int size;
	/**
	 * The side's leader: the best mil among its armies' leaders (ties: lowest army id), or null.
	 */
	final Person leader;
	/** The realm whose army the leader commands, or NONE. */
	final int leaderRealm;
	/** The month the side's first army arrived. */
	final int arrival;
	/** The side's name in events and tie-breaks: the lowest realm id its armies act for. */
	final int realm;

	BattleSide(World w, List<Army> armies) {
		this.armies = List.copyOf(armies);
		int total = 0;
		int first = Integer.MAX_VALUE;
		int lowest = Integer.MAX_VALUE;
		Person best = null;
		int bestRealm = World.NONE;
		for (Army a : armies) {
			total += a.size;
			first = Math.min(first, a.arrival);
			lowest = Math.min(lowest, Relations.acting(w, a));
			Person p = w.person(a.leader);
			if (p != null && (best == null || p.mil > best.mil)) {
				best = p;
				bestRealm = a.realm;
			}
		}
		this.size = total;
		this.arrival = first;
		this.realm = lowest;
		this.leader = best;
		this.leaderRealm = bestRealm;
	}

	int mil() {
		return leader == null ? 0 : leader.mil;
	}

	/** True if the province's controller is one of this side's realms or friendly to them. */
	boolean controls(World w, Province p) {
		for (Army a : armies) {
			if (Relations.friendly(w, Relations.acting(w, a), p.controller)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The side's total loss: every army loses the fraction of its own size, so the loss is shared
	 * in proportion.
	 */
	int losses(double fraction) {
		int total = 0;
		for (Army a : armies) {
			total += Math.min(a.size, Rounding.loss(a.size, fraction));
		}
		return total;
	}

	void lose(World w, double fraction) {
		for (Army a : armies) {
			Armies.lose(w, a, Rounding.loss(a.size, fraction));
		}
	}
}
