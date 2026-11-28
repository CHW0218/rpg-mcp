package lore.strategic.provinces;

import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Event;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Yearly migration of oppressed peoples (spec 11.4). */
public final class Migration {
	private Migration() {
	}

	public static void yearly(World w) {
		for (Province p : w.provinces) {
			Realm owner = w.realm(p.owner);
			if (owner == null) {
				continue;
			}
			for (int people = 0; people < WorldTuning.PEOPLES; people++) {
				if (owner.oppresses(people) && p.peoples[people] > 0) {
					leave(w, p, people);
				}
			}
		}
	}

	/**
	 * min(share, 2) points move to the province's majority people, or to the owner's primary people
	 * when the oppressed people is itself the majority (spec 16 item 10); then 1 point of the
	 * oppressed people is added to the nearest refuge, taken from that province's largest share.
	 */
	private static void leave(World w, Province p, int people) {
		int majority = p.majority();
		int gainer = majority == people ? w.realm(p.owner).people : majority;
		int moved = Math.min(p.peoples[people], ProvincesTuning.MIGRATION_ASSIMILATED);
		p.peoples[people] -= moved;
		p.peoples[gainer] += moved;
		if (p.peoples[people] == 0) {
			w.log(new Event.Expelled(w.now(), people, p.id));
		}
		Province refuge = refuge(w, p, people);
		if (refuge != null) {
			refuge.peoples[refuge.majority()] -= ProvincesTuning.MIGRATION_MOVED;
			refuge.peoples[people] += ProvincesTuning.MIGRATION_MOVED;
		}
	}

	/**
	 * The nearest other province (ties: lowest id) that is unowned or whose owner does not oppress
	 * the people.
	 */
	private static Province refuge(World w, Province from, int people) {
		Province best = null;
		for (Province p : w.provinces) {
			Realm owner = w.realm(p.owner);
			boolean safe = p != from && (owner == null || !owner.oppresses(people));
			if (safe && (best == null || Grid.distance(from.id, p.id) < Grid.distance(from.id, best.id))) {
				best = p;
			}
		}
		return best;
	}
}
