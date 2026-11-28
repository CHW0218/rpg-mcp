package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.companies.Companies;
import lore.strategic.companies.Contracts;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import lore.strategic.people.PeopleModule;
import lore.strategic.provinces.Devastation;
import lore.strategic.provinces.Domestic;
import lore.strategic.shared.Changes;
import org.junit.jupiter.api.Test;

/**
 * Spec 16 items 9, 11 and 12: settling, forts and cities. Fixture provinces 9 and 11 flank 10; 2
 * and 18 too.
 */
class DomesticTest {

	/** The kingdom owns 10 (capital) and 11, both beside unowned land. */
	@Test
	void theSumOfFortLevelsMayNotExceedTheNumberOfProvinces() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10, 11);
		r.treasury = 10_000;

		assertTrue(Domestic.fortify(f.w, r));
		assertTrue(Domestic.fortify(f.w, r));
		assertFalse(Domestic.fortify(f.w, r), "two provinces carry at most two fort levels");

		assertEquals(2, f.province(10).fort + f.province(11).fort);
	}

	/**
	 * Province 11 lies between the capital 10 and a friendly neighbour's 3, 12 and 19. The
	 * neighbour is large enough that the realm holds under 15% of the land and is not feared.
	 */
	@Test
	void onlyTheCapitalAndThreatenedBordersAreFortified() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10, 11);
		f.kingdom(0, 3, 12, 19, 4, 5, 6, 7, 13, 14, 15, 20, 21);
		Province inner = f.province(11);
		inner.prosperity = 10;
		r.treasury = 10_000;

		for (int act = 0; act < 8; act++) {
			Domestic.fortify(f.w, r);
		}

		assertEquals(0, inner.fort, "the richest province is not on a threatened border");
		assertEquals(2, f.province(10).fort, "a KINGDOM's capital is fortified to 2");
	}

	@Test
	void settlingKeepsFourTenthsOfTheOldSharesAndGivesTheRestToTheSettlers() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(1, 10);
		r.treasury = 200;
		Province wild = f.province(2);
		wild.peoples[0] = 0;
		wild.peoples[3] = 67;
		wild.peoples[4] = 33;
		f.dice.draws(0.0);

		assertTrue(Domestic.settle(f.w, r));

		assertEquals(r.id, wild.owner);
		assertEquals(26, wild.peoples[3], "67 x 0.4 rounded down");
		assertEquals(13, wild.peoples[4], "33 x 0.4 rounded down");
		assertEquals(61, wild.peoples[1], "the remainder goes to the settler's people");
		assertEquals(100, r.treasury);
	}

	@Test
	void aCityThatOwnsTwoProvincesDoesNotSettle() {
		Fixture f = new Fixture();
		Realm city = f.city(0, 10, 11);
		city.treasury = 200;
		f.dice.draws(0.0);

		assertFalse(Domestic.settle(f.w, city));
	}

	@Test
	void aCityThatOwnsFourProvincesBecomesAKingdom() {
		Fixture f = new Fixture();
		Realm city = f.city(0, 10, 11, 12);
		f.province(10).name = "Rend";
		city.name = "Free City of Rend";

		PeopleModule.crownCities(f.w);
		assertEquals(RealmKind.CITY, city.kind, "three provinces are not enough");

		Changes.owner(f.w, f.province(13), city.id);
		PeopleModule.crownCities(f.w);

		assertEquals(RealmKind.KINGDOM, city.kind);
		assertEquals("Kingdom of Rend", city.name);
		assertEquals("Free City of Rend", city.formerName);
		assertInstanceOf(Event.Crowned.class, f.w.log.events().get(f.w.log.size() - 1));
	}

	/** Design D rule 4: province 2, of the wild people 4, is passed over for 9. */
	@Test
	void theDeepWildIsNotSettledNorHeldAndUnownedLandDriftsTowardSixty() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(1, 10);
		r.treasury = 200;
		Province wild = f.province(2);
		wild.peoples[0] = 0;
		wild.peoples[4] = 100;
		f.dice.draws(0.0);

		assertTrue(Domestic.settle(f.w, r));
		assertEquals(World.NONE, wild.owner);
		assertEquals(r.id, f.province(9).owner);

		wild.devastation = 18;
		Realm company = Companies.raise(f.w, wild, 0);
		company.company.reclaim(wild.id, World.NONE);
		Contracts.monthly(f.w, company);
		assertEquals(CompanyState.IDLE, company.company.state);
		assertEquals(World.NONE, wild.owner);

		f.province(20).devastation = 0;
		Devastation.monthly(f.w);
		assertEquals(0.5, f.province(20).devastation, "0 + (60 - 0) / 120");
	}
}
