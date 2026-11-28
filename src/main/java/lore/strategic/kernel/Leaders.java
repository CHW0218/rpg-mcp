package lore.strategic.kernel;

import lore.strategic.model.Army;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/**
 * The death, in battle or of age, of a general or of a horde, company or rebel leader (spec 8.2,
 * 11.1).
 */
public final class Leaders {
	private Leaders() {
	}

	public static void die(World w, Realm r, Person p) {
		p.alive = false;
		Armies.unlead(w, p.id);
		switch (r.kind) {
		case KINGDOM, CITY -> r.generals.remove((Integer) p.id);
		case HORDE -> {
			replace(w, r);
			if (w.dice.chance(WorldTuning.HORDE_SPLIT_CHANCE)) {
				for (Army a : w.armiesOf(r.id)) {
					Armies.resize(w, a, a.size / WorldTuning.HALF);
				}
			}
		}
		case COMPANY -> replace(w, r);
		case REBELS -> r.ruler = World.NONE;
		}
	}

	/** A new leader (mil d4 + 1) takes over the realm and its armies. */
	private static void replace(World w, Realm r) {
		int mil = w.dice.d(WorldTuning.NEW_LEADER_MIL_DIE) + WorldTuning.NEW_LEADER_MIL_BONUS;
		Person leader = Persons.leader(w, r.people, mil);
		r.ruler = leader.id;
		for (Army a : w.armiesOf(r.id)) {
			a.leader = leader.id;
		}
	}
}
