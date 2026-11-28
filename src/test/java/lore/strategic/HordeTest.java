package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.SiteKind;
import lore.strategic.model.World;
import lore.strategic.shared.Changes;
import lore.strategic.war.Sieges;
import lore.strategic.wild.Hordes;
import org.junit.jupiter.api.Test;

/** Spec 8.3, 11.7 and 17.2: hordes. */
class HordeTest {
	private static final int TOWN = 10;
	private static final int WILDS = 30;

	@Test
	void aHordeOwnsAnUnownedProvinceAtOnce() {
		Fixture f = new Fixture();

		Realm horde = Hordes.appear(f.w, f.province(WILDS), 3000, 5);

		assertEquals(RealmKind.HORDE, horde.kind);
		assertEquals(4, horde.people);
		assertEquals(horde.id, f.province(WILDS).owner);
		assertEquals(3000, f.w.armiesOf(horde.id).get(0).size);
	}

	@Test
	void aHordeTakesOwnershipOnACompletedSiegeAndARealmWithACoreRetakesIt() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		Realm kingdom = f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		Realm horde = Hordes.appear(f.w, f.province(WILDS), 3000, 5);
		Army hordeArmy = f.w.armiesOf(horde.id).get(0);
		f.w.moveArmy(hordeArmy, TOWN);

		Sieges.step(f.w, town);
		Sieges.step(f.w, town);

		assertEquals(horde.id, town.owner, "the horde becomes owner as well");
		assertEquals(horde.id, town.controller);
		assertEquals(50.0, town.devastation);
		assertEquals(Fixture.PROSPERITY - 1, town.prosperity);
		assertTrue(town.cores.contains(kingdom.id), "the former owner keeps its core");

		f.w.moveArmy(hordeArmy, WILDS);
		f.army(kingdom, 1000, TOWN);
		Sieges.step(f.w, town);

		assertEquals(kingdom.id, town.owner, "a realm with a core becomes owner again");
		assertEquals(kingdom.id, town.controller);
		assertEquals(50.0, town.devastation, "retaking its own core adds no devastation");
	}

	@Test
	void aSackLeavesARuinInAProsperousProvince() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		town.devastation = 10;
		Realm horde = Hordes.appear(f.w, f.province(WILDS), 3000, 5);
		f.w.moveArmy(f.w.armiesOf(horde.id).get(0), TOWN);

		Sieges.step(f.w, town);
		Sieges.step(f.w, town);

		assertEquals(55.0, town.devastation, "10 + 50 x 0.9");
		assertEquals(1, town.sites.size());
		assertEquals(SiteKind.RUIN, town.sites.get(0).kind());
		assertEquals(2, town.sites.get(0).tier(), "clamp(1 + 4 / 3, 1, 4)");
	}

	@Test
	void aRealmWithoutACoreTakingHordeLandGainsOne() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		Realm kingdom = f.kingdom(0, 40);
		Realm horde = Hordes.appear(f.w, f.province(WILDS), 3000, 5);
		f.w.moveArmy(f.w.armiesOf(horde.id).get(0), TOWN);
		f.army(kingdom, 1000, WILDS);

		Sieges.step(f.w, f.province(WILDS));
		Sieges.step(f.w, f.province(WILDS));

		assertEquals(kingdom.id, f.province(WILDS).owner);
		assertTrue(f.province(WILDS).cores.contains(kingdom.id));
	}

	@Test
	void aSackOfLandAlreadyHalfRuinedCostsNoProsperity() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		town.devastation = 50;
		Realm horde = Hordes.appear(f.w, f.province(WILDS), 3000, 5);
		f.w.moveArmy(f.w.armiesOf(horde.id).get(0), TOWN);

		Sieges.step(f.w, town);
		Sieges.step(f.w, town);

		assertEquals(horde.id, town.owner);
		assertEquals(75.0, town.devastation, "50 + 50 x 0.5");
		assertEquals(Fixture.PROSPERITY, town.prosperity);
	}

	/** Design D rule 5. */
	@Test
	void retakenWildLandIsLeftUnowned() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		Realm kingdom = f.kingdom(0, 40);
		Province wilds = wild(f);
		Realm horde = Hordes.appear(f.w, wilds, 3000, 5);
		f.w.moveArmy(f.w.armiesOf(horde.id).get(0), TOWN);
		f.army(kingdom, 1000, WILDS);

		Sieges.step(f.w, wilds);
		Sieges.step(f.w, wilds);

		assertEquals(World.NONE, wilds.owner);
		assertEquals(World.NONE, wilds.controller);
	}

	/** Design D rule 7: the horde holds the wild from month 0 and the town from month 1. */
	@Test
	void aHordeSettlesAfterHoldingLandOutsideTheWildFor36Months() {
		Fixture f = new Fixture();
		Province wilds = wild(f);
		Realm horde = Hordes.appear(f.w, wilds, 3000, 5);
		f.w.month = 1;
		Changes.owner(f.w, f.province(TOWN), horde.id);

		f.w.month = 36;
		Hordes.settle(f.w);
		assertTrue(horde.alive, "35 months in the town, and wild land alone is no home");

		f.w.month = 37;
		Hordes.settle(f.w);
		Realm realm = f.w.realm(f.province(TOWN).owner);
		assertFalse(horde.alive);
		assertEquals(RealmKind.KINGDOM, realm.kind);
		assertEquals(realm.id, wilds.owner);
		assertTrue(wilds.cores.contains(realm.id));
		assertEquals(new Event.HordeSettled(37, horde.id, TOWN, realm.id), f.w.log.events().get(f.w.log.size() - 1));
	}

	private static Province wild(Fixture f) {
		Province p = f.province(WILDS);
		p.peoples[0] = 0;
		p.peoples[4] = 100;
		return p;
	}
}
