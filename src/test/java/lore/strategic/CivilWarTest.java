package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Cause;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.people.Court;
import lore.strategic.people.Pretenders;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Realms;
import org.junit.jupiter.api.Test;

/** Stage 1 spec b.7 and b.8: the split, the three endings of a civil war, and the coup. */
class CivilWarTest {

	/**
	 * Provinces 0 to 7 lie in a row, all of prosperity 5; the capital is 0. share = 0.50 + 0.025 x
	 * 2 - 0.005 x (75 - 55) = 0.45 (design B section 7).
	 */
	@Test
	void theShareSplitsLandArmiesManpowerAndCoin() {
		Fixture f = new Fixture();
		Realm crown = f.kingdom(0, 0, 1, 2, 3, 4, 5, 6, 7);
		crown.legitimacy = 75;
		crown.manpower = 2010;
		crown.treasury = 1010;
		Army home = f.army(crown, 1000, 0);
		Army field = f.army(crown, 2000, 3);
		Person pretender = Persons.kin(f.w, crown, 30, World.NONE);
		pretender.mil = 2;
		Pretenders.rise(f.w, crown, pretender);

		Realm party = f.w.realm(crown.id + 1);
		assertEquals(crown.id, party.pretenderOf);
		assertEquals(List.of(5, 6, 7), Realms.owned(f.w, party.id).stream().map(p -> p.id).toList(),
				"farthest first while within 0.45 x 40 = 18 prosperity");
		assertEquals(750, home.size, "1000 less round250(450)");
		assertEquals(1250, field.size, "2000 less round250(900)");
		assertEquals(List.of(1000), f.w.armiesOf(party.id).stream().map(a -> a.size).toList());
		assertEquals(5, f.w.armiesOf(party.id).get(0).province, "mustered at the side's capital");
		assertEquals(904, party.manpower);
		assertEquals(1106, crown.manpower);
		assertEquals(454, party.treasury);
		assertEquals(556, crown.treasury);
		War war = f.w.wars.get(0);
		assertEquals(Cause.THRONE, war.cause);
		assertEquals(party.id, war.attacker);

		Fixture g = new Fixture();
		Realm small = g.kingdom(0, 40, 41, 42);
		g.province(42).prosperity = 30;
		small.treasury = -100;
		Pretenders.rise(g.w, small, Persons.kin(g.w, small, 30, World.NONE));
		assertEquals(small.id + 1, g.province(42).owner, "at least one province, though it is over the share");
		assertEquals(small.id, g.province(41).owner, "share 0.65 at legitimacy 0");
		assertEquals(0, g.w.realm(small.id + 1).treasury, "a debt is not shared");
		assertEquals(-100, small.treasury);
	}

	@Test
	void thePretenderWinsOnTheCapitalOrSixTenthsOfTheLand() {
		Fixture capital = civilWar();
		Realm crown = capital.w.realm(0);
		Person pretender = capital.w.person(capital.w.realm(1).ruler);
		capital.occupy(0, capital.w.realm(1));
		Pretenders.monthly(capital.w);
		assertEquals(pretender.id, crown.ruler, "holding the crown's capital, at held 10 / 20");

		Fixture land = civilWar();
		crown = land.w.realm(0);
		Realm party = land.w.realm(1);
		Person old = land.w.person(crown.ruler);
		pretender = land.w.person(party.ruler);
		Pretenders.monthly(land.w);
		assertTrue(party.alive, "held 5 / 20");
		land.occupy(2, party);
		land.dice.draws(0.9);
		Pretenders.monthly(land.w);
		assertEquals(pretender.id, crown.ruler, "held 12 / 20 = 0.6");
		assertEquals(crown.id, old.exiledFrom, "lives at a draw of 0.5 or more");
		assertFalse(party.alive);
		assertEquals(crown.id, land.province(3).owner);
		assertEquals(crown.id, land.w.armiesAt(3).get(0).realm, "the side's army changes realm");
		assertEquals(1010, crown.treasury);
		assertEquals(1010, crown.manpower);
		assertEquals(65, crown.legitimacy, "of the house: 0.25 x 100 + 40");
		assertEquals(120, crown.crisisUntil);
		assertEquals(120, party.crisisUntil);
	}

	@Test
	void theCrownWinsAtNoLandHeldAndPartitionComesAtSixtyMonths() {
		Fixture put = civilWar();
		Realm crown = put.w.realm(0);
		Realm party = put.w.realm(1);
		crown.legitimacy = 50;
		put.occupy(3, crown);
		put.dice.draws(0.1);
		Pretenders.monthly(put.w);
		assertInstanceOf(Event.PretenderFell.class, put.w.log.events().get(put.w.log.size() - 1));
		assertFalse(put.w.person(party.ruler).alive, "dies at a draw under 0.6");
		assertFalse(party.alive);
		assertEquals(crown.id, put.province(3).owner);
		assertEquals(65, crown.legitimacy, "50 + 15");
		assertEquals(120, crown.crisisUntil);
		assertEquals(120, party.crisisUntil);

		Fixture divided = civilWar();
		crown = divided.w.realm(0);
		party = divided.w.realm(1);
		divided.w.month = 59;
		Pretenders.monthly(divided.w);
		assertEquals(crown.id, party.pretenderOf, "held 5 / 20 at 59 months: the war goes on");
		divided.w.month = 60;
		Pretenders.monthly(divided.w);
		assertEquals(World.NONE, party.pretenderOf);
		assertEquals("Kingdom of P3", party.name);
		assertEquals(50, party.legitimacy, "the first ruler of a new realm");
		assertEquals(180, party.truces.get(crown.id));
		assertTrue(divided.w.wars.isEmpty());
		assertEquals(180, party.crisisUntil);
		divided.w.month = 179;
		assertTrue(Pretenders.inCrisis(divided.w, crown));
		divided.w.month = 180;
		assertFalse(Pretenders.inCrisis(divided.w, crown));
	}

	/**
	 * Provinces 0 to 3 in a row, of prosperity 5, 3, 7 and 5; legitimacy 100 gives share 0.275, so
	 * the pretender takes province 3 alone, a quarter of the land, 250 of the army of 1000 in
	 * province 1, and 277 of manpower and treasury of 1010.
	 */
	private static Fixture civilWar() {
		Fixture f = new Fixture();
		Realm crown = f.kingdom(0, 0, 1, 2, 3);
		f.province(1).prosperity = 3;
		f.province(2).prosperity = 7;
		crown.legitimacy = 100;
		crown.manpower = 1010;
		crown.treasury = 1010;
		f.army(crown, 1000, 1);
		Pretenders.rise(f.w, crown, Persons.kin(f.w, crown, 30, World.NONE));
		return f;
	}

	@Test
	void aRealmOfTwoProvincesHasACoupNotAWar() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10, 11);
		Person cadet = Persons.kin(f.w, r, 30, World.NONE);
		f.dice.draws(0.003, 0.4, 0.9);
		Pretenders.roll(f.w, r, 0.004, false);

		assertEquals(cadet.id, r.ruler, "the roll fires and the coup succeeds at a draw under 0.5");
		assertTrue(f.w.wars.isEmpty());
		assertEquals(120, r.crisisUntil);
		Event.Coup coup = assertInstanceOf(Event.Coup.class, f.w.log.events().get(f.w.log.size() - 1));
		assertTrue(coup.seized());
	}

	/** Design D rule 6: an exile comes before a restless cadet, and dies by age like anyone. */
	@Test
	void anExileIsTheCandidateAheadOfAnAmbitiousCadetAndCanDie() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10);
		Person cadet = Persons.kin(f.w, r, 30, World.NONE);
		cadet.ambition = 3;
		Person exile = f.person(0, 70);
		exile.exiledFrom = r.id;
		assertEquals(exile, Pretenders.candidate(f.w, r));

		Fixture g = new Fixture();
		Person old = g.person(0, 70);
		old.exiledFrom = 0;
		g.dice.draws(0.17);
		Court.yearly(g.w);
		assertFalse(old.alive, "a draw of 0.17 is under the 0.18 chance at 70");
	}
}
