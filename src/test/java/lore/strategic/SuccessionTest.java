package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.people.Succession;
import org.junit.jupiter.api.Test;

/** Spec 11.1 and 16 item 15: death and what follows a ruler's death. */
class SuccessionTest {

	@Test
	void anAdultHeirSucceeds() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10);
		Person heir = f.person(0, 16);
		r.heir = heir.id;

		Succession.rulerDied(f.w, r);

		assertEquals(heir.id, r.ruler);
		assertEquals(World.NONE, r.heir);
		assertFalse(r.regency);
		assertEquals(0, r.stability);
		assertInstanceOf(Event.Succession.class, lastEvent(f));
	}

	@Test
	void aChildHeirSucceedsUnderARegency() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10);
		Person heir = f.person(0, 15);
		r.heir = heir.id;

		Succession.rulerDied(f.w, r);

		assertEquals(heir.id, r.ruler);
		assertTrue(r.regency);
		assertEquals(-1, r.stability);
		Event.Regency event = assertInstanceOf(Event.Regency.class, lastEvent(f));
		assertEquals(15, event.heirAge());
	}

	/**
	 * Realm 11 is kin and adjacent; realm 9 is adjacent but of another people; the realm at 40 is
	 * kin but far away, and large enough that no realm here holds over 15% of the land and is
	 * feared.
	 */
	@Test
	void withNoHeirTheThroneIsDisputedAndKinNeighboursGainThroneClaims() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10);
		Realm kin = f.kingdom(0, 11);
		Realm stranger = f.kingdom(1, 9);
		Realm distant = f.kingdom(0, 40, 41, 42, 43, 44, 45, 46);
		int old = r.ruler;
		f.dice.rolls(7);

		Succession.rulerDied(f.w, r);

		assertNotEquals(old, r.ruler);
		assertEquals(27, f.w.person(r.ruler).age(f.w.month), "aged 20 + d20");
		assertEquals(-2, r.stability);
		assertInstanceOf(Event.Disputed.class, lastEvent(f));
		assertEquals(f.w.month + 60, kin.throneClaims.get(r.id));
		assertTrue(stranger.throneClaims.isEmpty());
		assertTrue(distant.throneClaims.isEmpty());
	}

	@Test
	void aKinNeighbourUnderTruceGainsNoClaim() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10);
		Realm kin = f.kingdom(0, 11);
		kin.truces.put(r.id, f.w.month + 12);

		Succession.rulerDied(f.w, r);

		assertTrue(kin.throneClaims.isEmpty());
	}

	@Test
	void theYearlyChanceOfDeathRisesWithAge() {
		assertEquals(0.005, Succession.deathChance(39));
		assertEquals(0.02, Succession.deathChance(40));
		assertEquals(0.02, Succession.deathChance(59));
		assertEquals(0.06, Succession.deathChance(60));
		assertEquals(0.06, Succession.deathChance(69));
		assertEquals(0.18, Succession.deathChance(70));
	}

	private static Event lastEvent(Fixture f) {
		return f.w.log.events().get(f.w.log.size() - 1);
	}
}
