package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.economy.Economy;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import org.junit.jupiter.api.Test;

/**
 * Spec 5.2 as revised by 16 items 5 and 6 and by 17.1, 17.2 and 17.5: the realm economy. A fixture
 * province of prosperity 5 at price ratio 1 yields 5 x 1.2 = 6 at the capital and 6 x 0.88 one step
 * away, so a kingdom of two provinces has an income of 11, a base income of 10 and a debt limit of
 * -60. The realms with armies are at war, so that nobody stands down.
 */
class EconomyTest {

	private static Realm kingdomAtWar(Fixture f) {
		Realm r = f.kingdom(0, 10, 11);
		f.war(f.kingdom(0, 40), r);
		return r;
	}

	@Test
	void incomeLessUpkeepIsAddedToTheTreasuryWhichThenLeaksTwoPercent() {
		Fixture f = new Fixture();
		Realm r = kingdomAtWar(f);
		f.province(10).fort = 2;
		f.army(r, 1100, 10);
		r.treasury = 100;

		Economy.realm(f.w, r);

		assertEquals(11, r.income);
		assertEquals(101, r.treasury, "100 + 11 - (5 + 2) = 104, less ceil(2%) = 3");
		assertEquals(2350, r.maxManpower, "250 x (5 + 5 x 0.88)");
		assertEquals(20, r.manpower, "manpower recovers ceil(2350 / 120)");
	}

	@Test
	void incomeFallsWithDevastation() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10, 11);
		f.province(10).devastation = 50;

		Economy.realm(f.w, r);

		assertEquals(8, r.income, "5 x 0.5 x 1.2 + 5.28");
	}

	@Test
	void anOccupiedProvincePaysNothingAndItsFortCostsNothing() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10, 11);
		Realm enemy = f.kingdom(0, 40);
		f.war(enemy, r);
		f.province(11).fort = 2;
		f.occupy(11, enemy);

		Economy.realm(f.w, r);

		assertEquals(6, r.income);
		assertEquals(1250, r.maxManpower);
		assertEquals(5, r.treasury, "no upkeep for the occupied fort; 6 less ceil(2%)");
	}

	@Test
	void aNegativeTreasuryCostsEveryArmyFivePercent() {
		Fixture f = new Fixture();
		Realm r = kingdomAtWar(f);
		Army large = f.army(r, 1000, 10);
		Army small = f.army(r, 250, 11);
		r.treasury = -20;

		Economy.realm(f.w, r);

		assertEquals(-14, r.treasury, "-20 + 11 - 5");
		assertEquals(950, large.size);
		assertEquals(237, small.size, "5% of 250 is 12.5, rounded to 13");
		assertFalse(f.w.log.events().stream().anyMatch(e -> e instanceof Event.Bankrupt));
	}

	@Test
	void aTreasuryThatIsNotNegativeLosesNobody() {
		Fixture f = new Fixture();
		Realm r = kingdomAtWar(f);
		Army army = f.army(r, 1000, 10);
		r.treasury = -7;

		Economy.realm(f.w, r);

		assertEquals(0, r.treasury, "-7 + 11 - 4");
		assertEquals(1000, army.size);
	}

	/** Upkeep is 11 + 4 = 15, so the treasury goes from -57 to -61, below -6 x 10. */
	@Test
	void bankruptcyHalvesArmies() {
		Fixture f = new Fixture();
		Realm r = kingdomAtWar(f);
		Army large = f.army(r, 2750, 10);
		Army small = f.army(r, 1000, 11);
		r.treasury = -57;
		r.stability = 1;

		Economy.realm(f.w, r);

		assertEquals(1250, large.size, "2750 less 5% is 2612; half, rounded down to a multiple of 250");
		assertEquals(250, small.size, "1000 less 5% is 950; half is 475, rounded down to 250");
		assertEquals(0, r.stability);
		assertEquals(0, r.treasury);
		assertEquals(f.w.month, r.lastBankruptMonth);
		assertTrue(f.w.log.events().stream().anyMatch(e -> e instanceof Event.Bankrupt));
	}

	@Test
	void aRealmAtTheDebtLimitIsNotYetBankrupt() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10, 11);
		r.treasury = -71;

		Economy.realm(f.w, r);

		assertEquals(-60, r.treasury, "treasury must fall below -6 x base income");
		assertEquals(0, r.stability);
	}

	@Test
	void forOneHundredAndTwentyMonthsAfterABankruptcyTheTreasuryIsClampedInstead() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10, 11);
		f.w.month = 500;
		r.lastBankruptMonth = 380;
		r.treasury = -200;

		Economy.realm(f.w, r);
		assertEquals(-60, r.treasury);
		assertEquals(0, r.stability);

		f.w.month = 501;
		r.treasury = -200;
		Economy.realm(f.w, r);
		assertEquals(0, r.treasury, "121 months on, the realm can go bankrupt again");
		assertEquals(-1, r.stability);
	}

	@Test
	void tributeMovesTwentyPercentOfIncome() {
		Fixture f = new Fixture();
		Realm overlord = f.kingdom(0, 40);
		Realm tributary = f.kingdom(0, 10, 11);
		tributary.overlord = overlord.id;

		Economy.realm(f.w, tributary);

		assertEquals(2, overlord.treasury, "20% of 11, rounded down");
		assertEquals(8, tributary.treasury, "11 - 2 = 9, less ceil(2%)");
	}
}
