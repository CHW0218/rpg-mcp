package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.people.Legitimacy;
import lore.strategic.people.Legitimacy.How;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Persons;
import org.junit.jupiter.api.Test;

/** Stage 1 spec b.4: legitimacy at accession, each year, and its latch. */
class LegitimacyTest {

	/**
	 * The previous ruler's legitimacy is 80, so a quarter of it is 20; the first ruler carries
	 * none.
	 */
	@Test
	void atAccessionByEachRow() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10);
		double[] expected = {65, 55, 55, 60, 50, 40, 50}; // CHILD, CADET, CHOSEN, USURPER_KIN, USURPER, FOUNDER, FIRST
		for (How how : How.values()) {
			r.legitimacy = 80;
			Legitimacy.atAccession(f.w, r, how);
			assertEquals(expected[how.ordinal()], r.legitimacy, how.name());
		}
		Changes.ruler(f.w, r, f.person(0, 10));
		r.legitimacy = 80;
		Legitimacy.atAccession(f.w, r, How.CHILD);
		assertEquals(50, r.legitimacy, "a child under 16: -15");
		r.legitimacy = 70;
		Legitimacy.atAccession(f.w, r, How.FOUNDER);
		assertTrue(r.legitimacy < 40, "a founder of a new house");
	}

	/** From legitimacy 0 one yearly step moves an eighth of the way to the target. */
	@Test
	void theYearlyTarget() {
		Fixture f = new Fixture();
		Realm fresh = f.kingdom(0, 10);
		Legitimacy.yearly(f.w, fresh);
		assertEquals(50 / 8.0, fresh.legitimacy, "a new ruler alone");

		Realm settled = f.kingdom(0, 20);
		settled.reignStart = -12 * WorldTuning.MONTHS_PER_YEAR;
		Persons.kin(f.w, settled, 20, settled.ruler);
		Persons.kin(f.w, settled, 40, World.NONE);
		settled.warsWon = 3;
		settled.warsLost = 1;
		Legitimacy.yearly(f.w, settled);
		assertEquals(100 / 8.0, settled.legitimacy, "50 + 30 + 10 + 4 + 20 - 10 = 104, clamped to 100");

		Realm weak = f.kingdom(0, 30);
		Changes.ruler(f.w, weak, f.person(0, 10));
		weak.exhaustion = 9;
		weak.warsLost = 2;
		Legitimacy.yearly(f.w, weak);
		assertEquals(5 / 8.0, weak.legitimacy, "50 - 20 - 15 - 10");

		Realm peaceful = f.kingdom(0, 40);
		peaceful.legitimacy = 50;
		Persons.kin(f.w, peaceful, 0, peaceful.ruler);
		for (int year = 1; year <= 15; year++) {
			f.w.month += WorldTuning.MONTHS_PER_YEAR;
			Legitimacy.yearly(f.w, peaceful);
		}
		assertEquals(80.71, peaceful.legitimacy, 0.01, "a ruler at peace with a child, from 50, after 15 years");
	}

	@Test
	void theLatchArmsBelowFortyAndDisarmsAtSixty() {
		Realm r = new Fixture().kingdom(0, 10);
		boolean[] expected = {false, true, true, false};
		double[] values = {40, 39.9, 59.9, 60};
		for (int i = 0; i < values.length; i++) {
			r.legitimacy = values[i];
			assertEquals(expected[i], Legitimacy.uneasy(r), "at " + values[i]);
		}
	}
}
