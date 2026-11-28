package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import lore.strategic.model.Policy;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.provinces.Unrest;
import org.junit.jupiter.api.Test;

/**
 * Spec 17.3: pressure = devastation/20 + oppressed/20 + 0.5 x dist + exhaustion/4 - 2 x (step - 2)
 * - 2 - aftermath - (3 if a friendly army of at least 1000 is present); target = clamp(20 x
 * pressure, 0, 100); unrest moves a twelfth of the way to the target each month.
 */
class UnrestTest {
	private static final int TOWN = 10;

	@Test
	void aQuietProvinceOfAStableRealm() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		owner.step = 3;

		assertEquals(-4.0, Unrest.pressure(f.w, f.province(TOWN), owner, 0), "-2 x (3 - 2) - 2");
		assertEquals(0.0, Unrest.target(f.w, f.province(TOWN), owner, 0));
	}

	@Test
	void aDevastatedDistantProvinceOfAnUnstableRealm() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		Province town = f.province(TOWN);
		town.devastation = 40;
		town.peoples[0] = 75;
		town.peoples[1] = 25;
		owner.policy[1] = Policy.OPPRESSED;
		owner.step = 1;
		owner.exhaustion = 6;

		assertEquals(5.75, Unrest.pressure(f.w, town, owner, 2), 1e-9, "40/20 + 25/20 + 0.5 x 2 + 6/4 + 2 - 2");
		assertEquals(100.0, Unrest.target(f.w, town, owner, 2), "20 x 5.75 clamps to 100");
	}

	@Test
	void aGarrisonAndTheAftermathOfARisingLowerThePressure() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		owner.step = 2;
		Province town = f.province(TOWN);
		town.devastation = 100;
		town.peoples[0] = 0;
		town.peoples[4] = 100;
		town.aftermath = 2.5;
		owner.exhaustion = 20;
		f.army(owner, 1000, TOWN);

		assertEquals(7.5, Unrest.pressure(f.w, town, owner, 0), 1e-9, "100/20 + 100/20 + 20/4 - 2 - 2.5 - 3");
	}

	/**
	 * Province 41 is next to the capital 40: pressure 60/20 + 0.5 - 2 = 1.5, so the target is 30.
	 */
	@Test
	void unrestMovesATwelfthOfTheWayToItsTargetEachMonth() {
		Fixture f = new Fixture();
		f.kingdom(0, 40, 41).step = 2;
		Province town = f.province(41);
		town.devastation = 60;
		town.unrest = 6;

		Unrest.monthly(f.w);

		assertEquals(8.0, town.unrest, 1e-9, "6 + (30 - 6) / 12");
	}

	@Test
	void onlyLandedOwnersCarryUnrestAndAnOccupiedProvinceKeepsWhatItHas() {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, 40, TOWN);
		Realm enemy = f.kingdom(0, 47);
		f.war(enemy, owner);
		f.province(TOWN).devastation = 100;
		f.province(TOWN).unrest = 30;
		f.occupy(TOWN, enemy);
		f.province(TOWN + 1).unrest = 50;

		Unrest.monthly(f.w);

		assertEquals(30.0, f.province(TOWN).unrest);
		assertEquals(0.0, f.province(TOWN + 1).unrest, "an unowned province has unrest 0");
	}
}
