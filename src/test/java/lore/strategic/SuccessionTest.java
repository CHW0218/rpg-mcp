package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.people.Succession;
import lore.strategic.shared.Persons;
import org.junit.jupiter.api.Test;

/** Stage 1 spec b.3 and b.6: the heir by each law, and the death roll. */
class SuccessionTest {

	@Test
	void theHeirByEachLaw() {
		Fixture f = court(0, new int[] {5, 12}, new int[] {40});
		Realm r = f.w.realms.get(0);
		assertEquals(r.kin.get(1), Succession.successor(f.w, r).id, "single heir: the eldest child, of any age");
		r.kin.subList(0, 2).clear();
		assertEquals(r.kin.get(0), Succession.successor(f.w, r).id, "single heir: the cadet when no child");

		Fixture e = court(1, new int[] {20}, new int[] {30});
		Realm elective = e.w.realms.get(0);
		elective.generals.add(e.person(1, 40).id);
		e.dice.rolls(2, 5, 3);
		assertEquals(elective.kin.get(1), Succession.successor(e.w, elective).id, "the court's choice: 0+2, 0+5, 0+3");

		Fixture n = court(0, new int[0], new int[0]);
		Realm none = n.w.realms.get(0);
		int old = none.ruler;
		int oldHouse = none.house;
		n.dice.rolls(7);
		Succession.rulerDied(n.w, none);
		assertNotEquals(old, none.ruler);
		assertEquals(27, n.w.person(none.ruler).age(n.w.month), "a new person aged 20 + d20");
		assertNotEquals(oldHouse, none.house);
		assertEquals(none.house, n.w.person(none.ruler).house);
		assertInstanceOf(Event.NewHouse.class, n.w.log.events().get(n.w.log.size() - 1));
	}

	/**
	 * Rows: single heir to an adult child, to a child under 16, to a cadet; a new house (people 4
	 * follow NONE; a restless general is the candidate); elective to a child, to another.
	 */
	@Test
	void eachRowOfTheDeathRollTableFiresAtItsChance() {
		double[] chances = {0.03, 0.06, 0.08, 0.20, 0.14, 0.22};
		for (int row = 0; row < chances.length; row++) {
			for (double draw : new double[] {chances[row] - 1e-9, chances[row]}) {
				Fixture f = switch (row) {
				case 0 -> court(0, new int[] {20}, new int[] {30});
				case 1 -> court(0, new int[] {10}, new int[] {30});
				case 2 -> court(0, new int[0], new int[] {30, 25});
				case 3 -> court(4, new int[0], new int[0]);
				default -> court(1, new int[] {20}, new int[] {30});
				};
				Realm r = f.w.realms.get(0);
				Person general = f.person(0, 40);
				general.ambition = 2;
				r.generals.add(general.id);
				f.dice.rolls(row == 4 ? 6 : 1, row == 4 ? 1 : 6)
						.draws(row == 3 ? new double[] {0.5, 0.5, 0.5, 0.5, draw} : new double[] {0.5, draw}); // row 3: the temper
				Succession.rulerDied(f.w, r);
				assertEquals(draw < chances[row] ? 1 : 0, f.w.stats.fired[0], "row " + row + " draw " + draw);
			}
		}
	}

	/**
	 * A one-province realm of the people with children of the ruler and cadets of the given ages.
	 */
	private static Fixture court(int people, int[] children, int[] cadets) {
		Fixture f = new Fixture();
		Realm r = f.kingdom(people, 10);
		for (int age : children) {
			Persons.kin(f.w, r, age, r.ruler);
		}
		for (int age : cadets) {
			Persons.kin(f.w, r, age, World.NONE);
		}
		return f;
	}
}
