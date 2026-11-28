package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.model.Army;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.SiteKind;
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
}
