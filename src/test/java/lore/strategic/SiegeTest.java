package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.model.Army;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.SiteKind;
import lore.strategic.war.Siege;
import lore.strategic.war.Sieges;
import org.junit.jupiter.api.Test;

/** Spec 8.3 as revised by 16 items 4 and 14 and by 17.2: sieges. */
class SiegeTest {
	private static final int TOWN = 10;

	@Test
	void monthsRequiredForEachFortLevel() {
		assertEquals(2, Siege.monthsRequired(0, false));
		assertEquals(6, Siege.monthsRequired(1, false));
		assertEquals(10, Siege.monthsRequired(2, false));
		assertEquals(14, Siege.monthsRequired(3, false));
	}

	@Test
	void monthsAreHalvedRoundedUpForACore() {
		assertEquals(1, Siege.monthsRequired(0, true));
		assertEquals(3, Siege.monthsRequired(1, true));
		assertEquals(5, Siege.monthsRequired(2, true));
		assertEquals(7, Siege.monthsRequired(3, true));
	}

	@Test
	void sizeNeededIs250TimesOnePlusThreeTimesFort() {
		assertEquals(250, Siege.sizeNeeded(0));
		assertEquals(1000, Siege.sizeNeeded(1));
		assertEquals(1750, Siege.sizeNeeded(2));
		assertEquals(2500, Siege.sizeNeeded(3));
	}

	/** Design stage 10, section 4: a winter month counts for half. */
	@Test
	void aWinterMonthCountsForHalf() {
		Fixture f = new Fixture();
		Realm attacker = f.kingdom(0, 0);
		Realm defender = f.kingdom(0, 47, TOWN);
		f.war(attacker, defender);
		Province town = f.province(TOWN);
		town.fort = 1;
		f.army(attacker, 2000, TOWN);
		Sieges.step(f.w, town);
		assertEquals(0, town.siege.months, "January: half a month");
		f.w.month = 1;
		Sieges.step(f.w, town);
		assertEquals(1, town.siege.months, "February: the second half");
		f.w.month = 2;
		Sieges.step(f.w, town);
		assertEquals(2, town.siege.months, "March: a whole month");
	}

	@Test
	void progressRisesMonthlyAndResetsWhenTheBesiegerLeaves() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		Realm attacker = f.kingdom(0, 0);
		Realm defender = f.kingdom(0, 47, TOWN);
		f.war(attacker, defender);
		Province town = f.province(TOWN);
		town.fort = 1;
		Army army = f.army(attacker, 2000, TOWN);

		Sieges.step(f.w, town);
		Sieges.step(f.w, town);
		assertNotNull(town.siege);
		assertEquals(attacker.id, town.siege.besieger);
		assertEquals(2, town.siege.months);
		assertEquals(1960, army.size, "1% attrition each month");

		f.w.moveArmy(army, TOWN + 1);
		Sieges.step(f.w, town);
		assertNull(town.siege);
	}

	@Test
	void aCompletedSiegeGivesControlAndRaisesDevastationAndUnrest() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		Realm attacker = f.kingdom(0, 0);
		Realm defender = f.kingdom(0, 47, TOWN);
		f.war(attacker, defender);
		Province town = f.province(TOWN);
		f.army(attacker, 1000, TOWN);

		Sieges.step(f.w, town);
		assertEquals(defender.id, town.controller, "an unfortified province holds for two months");
		Sieges.step(f.w, town);

		assertEquals(attacker.id, town.controller);
		assertEquals(defender.id, town.owner);
		assertEquals(30.0, town.devastation);
		assertEquals(20.0, town.unrest);
		assertNull(town.siege);
		assertTrue(town.sites.isEmpty(), "below devastation 50 a sack leaves no ruin");
	}

	/** A core of the besieger falls in one month, unless it is also a core of its controller. */
	@Test
	void aCoreOfBothSidesIsNotHalved() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		Realm attacker = f.kingdom(0, 0);
		Realm defender = f.kingdom(0, 47, TOWN, TOWN + 2);
		f.war(attacker, defender);
		Province shared = f.province(TOWN);
		Province lost = f.province(TOWN + 2);
		shared.cores.add(attacker.id);
		lost.cores.add(attacker.id);
		lost.cores.remove(defender.id);
		f.army(attacker, 1000, TOWN);
		f.army(attacker, 1000, TOWN + 2);
		Sieges.step(f.w, shared);
		Sieges.step(f.w, lost);
		assertEquals(defender.id, shared.controller, "a core of both holds for two months");
		assertEquals(attacker.id, lost.controller);
	}

	/** 30 + 30 x 0.7 = 51, and the fixture's prosperity of 5 gives tier clamp(1 + 5 / 3, 1, 4). */
	@Test
	void aSackThatLeavesAProsperousProvinceHalfDevastatedLeavesARuin() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		Realm attacker = f.kingdom(0, 0);
		Realm defender = f.kingdom(0, 47, TOWN);
		f.war(attacker, defender);
		Province town = f.province(TOWN);
		town.devastation = 30;
		f.army(attacker, 1000, TOWN);

		Sieges.step(f.w, town);
		Sieges.step(f.w, town);

		assertEquals(51.0, town.devastation, 1e-9);
		assertEquals(1, town.sites.size());
		assertEquals(SiteKind.RUIN, town.sites.get(0).kind());
		assertEquals(2, town.sites.get(0).tier());
	}

	@Test
	void anArmyBelowTheSizeNeededDoesNotBesiege() {
		Fixture f = new Fixture();
		Realm attacker = f.kingdom(0, 0);
		Realm defender = f.kingdom(0, 47, TOWN);
		f.war(attacker, defender);
		Province town = f.province(TOWN);
		town.fort = 1;
		f.army(attacker, 999, TOWN);

		Sieges.step(f.w, town);

		assertNull(town.siege);
	}

	/** Realm 2 is at war with the occupier but not with the owner. */
	@Test
	void aThirdPartysSiegeHandsControlToTheOwner() {
		Fixture f = new Fixture();
		f.w.month = Fixture.SUMMER;
		Realm owner = f.kingdom(0, 47, TOWN);
		Realm occupier = f.kingdom(0, 0);
		Realm thirdParty = f.kingdom(0, 30);
		f.war(occupier, owner);
		f.war(thirdParty, occupier);
		Province town = f.province(TOWN);
		f.occupy(TOWN, occupier);
		f.army(thirdParty, 1000, TOWN);

		Sieges.step(f.w, town);
		Sieges.step(f.w, town);

		assertEquals(owner.id, town.controller);
	}
}
