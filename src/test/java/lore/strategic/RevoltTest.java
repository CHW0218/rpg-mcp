package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import lore.strategic.provinces.Revolts;
import lore.strategic.provinces.Unrest;
import lore.strategic.shared.Changes;
import lore.strategic.war.Siege;
import lore.strategic.war.Sieges;
import org.junit.jupiter.api.Test;

/** Spec 6.2 as revised by 16 item 8 and 17.3: revolts. */
class RevoltTest {
	private static final int TOWN = 10;

	/**
	 * Step 1 and devastation 100 hold unrest at 100, where the monthly chance of a rising is 0.02.
	 */
	@Test
	void aRisingRaisesRebels() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		owner.step = 1;
		Province town = f.province(TOWN);
		town.devastation = 100;
		town.unrest = 100;
		f.dice.draws(0.01);

		Unrest.monthly(f.w);

		List<Realm> rebels = f.w.living(RealmKind.REBELS);
		assertEquals(1, rebels.size());
		assertEquals(TOWN, rebels.get(0).rebellion.home);
		assertEquals(0, rebels.get(0).people, "the majority people when none is oppressed");
		List<Army> armies = f.w.armiesOf(rebels.get(0).id);
		assertEquals(1, armies.size());
		assertEquals(300 * Fixture.PROSPERITY, armies.get(0).size);
		assertEquals(TOWN, armies.get(0).province);
		assertEquals(0.0, town.unrest);
		assertEquals(f.w.year(), owner.lastRevoltYear);
	}

	@Test
	void rebelsAreOfTheLargestOppressedPeople() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		town.peoples[0] = 70;
		town.peoples[4] = 30;

		Revolts.rise(f.w, town, owner);

		assertEquals(4, f.w.living(RealmKind.REBELS).get(0).people);
	}

	@Test
	void noNewRisingStartsWhileTheRebelsAreInTheField() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, TOWN);
		owner.step = 1;
		Province town = f.province(TOWN);
		Revolts.rise(f.w, town, owner);
		town.devastation = 100;
		town.unrest = 100;
		f.dice.draws(0.0);

		Unrest.monthly(f.w);

		assertEquals(1, f.w.living(RealmKind.REBELS).size());
		assertEquals(1500, f.w.armies.get(0).size);
	}

	/** 300 rebels are far too few for a fort of 2 by the usual rule, and need 6 + 6 x 2 months. */
	@Test
	void rebelsBesiegeTheirProvinceWhateverTheirSize() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		Realm owner = f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		town.prosperity = 1;
		town.fort = 2;
		Realm rebels = Revolts.rise(f.w, town, owner);
		assertEquals(6, Siege.rebelMonthsRequired(0));
		assertEquals(18, Siege.rebelMonthsRequired(2));

		for (int month = 0; month < 17; month++) {
			Sieges.step(f.w, town);
		}
		assertEquals(owner.id, town.controller);
		Sieges.step(f.w, town);

		assertEquals(rebels.id, town.controller);
	}

	@Test
	void twelveMonthsOfControlFoundARealm() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		town.devastation = 90;
		Realm rebels = Revolts.rise(f.w, town, owner);
		int leader = rebels.ruler;
		Army army = f.w.armiesOf(rebels.id).get(0);
		town.controller = rebels.id;

		for (int month = 0; month < 11; month++) {
			Revolts.monthly(f.w);
		}
		assertTrue(rebels.alive, "eleven months are not enough");
		Revolts.monthly(f.w);

		assertFalse(rebels.alive);
		Realm founded = f.w.realm(town.owner);
		assertEquals(RealmKind.KINGDOM, founded.kind, "prosperity 5 is below 6, so a KINGDOM");
		assertEquals(town.id, founded.capital);
		assertEquals(founded.id, town.controller);
		assertEquals(leader, founded.ruler);
		assertEquals(founded.id, army.realm);
		assertEquals(4, founded.step);
		assertEquals(30, founded.treasury);
		assertEquals(687, founded.manpower, "half of 250 x prosperity 5 x 1.1 at step 4");
		assertEquals(40, town.devastation, "devastation is reduced to at most 40");
		assertTrue(town.cores.contains(owner.id), "the old owner keeps its core");
		assertTrue(town.cores.contains(founded.id));
		assertTrue(owner.underTruce(founded.id, f.w.month + 119));
		assertFalse(owner.underTruce(founded.id, f.w.month + 120));
	}

	@Test
	void aProsperousProvinceFoundsACity() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		town.prosperity = 6;
		Realm rebels = Revolts.rise(f.w, town, owner);
		town.controller = rebels.id;

		for (int month = 0; month < 12; month++) {
			Revolts.monthly(f.w);
		}

		assertEquals(RealmKind.CITY, f.w.realm(town.owner).kind);
	}

	/**
	 * The rebels are of people 1; the kingdom next door at 11 has people 1 as its primary people.
	 */
	@Test
	void twelveMonthsOfControlDefectToANeighbourOfTheSamePeople() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		Realm neighbour = f.kingdom(1, 11);
		Province town = f.province(TOWN);
		town.peoples[0] = 0;
		town.peoples[1] = 100;
		Realm rebels = Revolts.rise(f.w, town, owner);
		town.controller = rebels.id;

		for (int month = 0; month < 12; month++) {
			Revolts.monthly(f.w);
		}

		assertFalse(rebels.alive);
		assertTrue(f.w.armiesOf(rebels.id).isEmpty());
		assertEquals(neighbour.id, town.owner);
		assertEquals(neighbour.id, town.controller);
		assertTrue(town.cores.contains(neighbour.id));
	}

	@Test
	void rebelsOfTheWildPeopleLoseTheProvinceToTheWild() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		town.peoples[0] = 0;
		town.peoples[4] = 100;
		town.devastation = 10;
		Realm rebels = Revolts.rise(f.w, town, owner);
		town.controller = rebels.id;
		int realms = f.w.realms.size();

		for (int month = 0; month < 12; month++) {
			Revolts.monthly(f.w);
		}

		assertFalse(rebels.alive);
		assertTrue(f.w.armies.isEmpty(), "the rebels disband");
		assertEquals(World.NONE, town.owner);
		assertEquals(World.NONE, town.controller);
		assertEquals(40, town.devastation, "devastation becomes at least 40");
		assertEquals(realms, f.w.realms.size(), "no realm is founded");
		assertTrue(f.w.log.events().stream().anyMatch(e -> e instanceof Event.LostToWild));
	}

	@Test
	void whenARisingEndsUnrestFallsToZeroAndTheAftermathBegins() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		Realm rebels = Revolts.rise(f.w, town, owner);
		town.unrest = 70;

		Changes.removeArmy(f.w, f.w.armiesOf(rebels.id).get(0));

		assertFalse(rebels.alive);
		assertEquals(0.0, town.unrest);
		assertEquals(5.0, town.aftermath);

		Unrest.monthly(f.w);
		assertEquals(5.0 - 5.0 / 120, town.aftermath, 1e-9, "the aftermath falls by 5/120 a month");
		for (int month = 1; month < 120; month++) {
			Unrest.monthly(f.w);
		}
		assertEquals(0.0, town.aftermath, 1e-9);
	}
}
