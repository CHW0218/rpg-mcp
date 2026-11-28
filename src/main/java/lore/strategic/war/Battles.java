package lore.strategic.war;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import lore.strategic.model.Army;
import lore.strategic.model.Province;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.shared.Relations;

/**
 * Tick step 7 (spec 8.2): in each province where hostile armies stand, one battle for each War in
 * ascending id, then one for each horde or rebel realm in ascending id against everything hostile
 * to it. An army fights once a month.
 */
public final class Battles {
	private Battles() {
	}

	public static void monthly(World w) {
		for (Province p : w.provinces) {
			if (w.armiesAt(p.id).size() < 2) {
				continue;
			}
			for (War war : new ArrayList<>(w.wars)) {
				List<Army> attackers = fresh(w, p, a -> war.onAttackerSide(Relations.acting(w, a)));
				List<Army> defenders = fresh(w, p, a -> war.onDefenderSide(Relations.acting(w, a)));
				if (!attackers.isEmpty() && !defenders.isEmpty() && w.wars.contains(war)) {
					Battle.fight(w, p, attackers, defenders, war);
				}
			}
			for (int realm : hordesAndRebelsAt(w, p)) {
				List<Army> band = fresh(w, p, a -> a.realm == realm);
				List<Army> enemies = fresh(w, p, a -> Relations.hostile(w, a, realm));
				if (!band.isEmpty() && !enemies.isEmpty()) {
					Battle.fight(w, p, band, enemies, null);
				}
			}
		}
	}

	private interface ArmyTest {
		boolean test(Army a);
	}

	/** Armies in the province that pass the test and have not fought this month, ascending id. */
	private static List<Army> fresh(World w, Province p, ArmyTest test) {
		List<Army> out = new ArrayList<>();
		for (Army a : w.armiesAt(p.id)) {
			if (a.lastBattle != w.month && test.test(a)) {
				out.add(a);
			}
		}
		return out;
	}

	private static TreeSet<Integer> hordesAndRebelsAt(World w, Province p) {
		TreeSet<Integer> out = new TreeSet<>();
		for (Army a : w.armiesAt(p.id)) {
			if (Relations.hordeOrRebels(w, a.realm)) {
				out.add(a.realm);
			}
		}
		return out;
	}
}
