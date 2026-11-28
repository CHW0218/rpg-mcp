package lore.bridge;

import java.util.List;
import java.util.Map;
import lore.strategic.model.Person;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Database;

/** The campaign's world and ledger as the bridge holds them, for the engine's tests. */
public final class Worlds {
	private Worlds() {
	}

	public static World world(Database db, long cid) {
		return db.read(tx -> WorldStore.world(tx, cid));
	}

	/**
	 * A local person whose name a living person of the world bears elsewhere: their province,
	 * office and name, and where the other stands; or null.
	 */
	public static String[] namesake(World w) {
		for (Locals.Local l : Locals.all(w)) {
			for (Person p : w.persons) {
				if (p.alive && p.name.equals(l.name()) && People.where(w, p) != l.province()) {
					return new String[] {String.valueOf(l.province()), l.office(w), l.name(),
							String.valueOf(People.where(w, p))};
				}
			}
		}
		return null;
	}

	/** The age of the present holder of the office in the province. */
	public static int age(World w, int province, String role) {
		return Locals.of(w, province, role).age();
	}

	/** The pasts of the province's hands for hire, in order. */
	public static List<String> pasts(World w, int province) {
		return Locals.hands(w, w.provinces[province], Locals.town(w, w.provinces[province])).stream()
				.map(l -> l.past().text()).toList();
	}

	/** Whether the road into the province has nothing to say: no hooks. */
	public static boolean quiet(World w, int province) {
		return Places.hooks(w, Map.of(), province).isEmpty();
	}

	/** The ledger's entries and the deeds noted in it, in words. */
	public static String ledger(Database db, long cid) {
		return db.read(tx -> WorldStore.ledger(tx, cid).entries + " " + WorldStore.ledger(tx, cid).done);
	}
}
