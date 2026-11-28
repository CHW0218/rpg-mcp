package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.companies.Companies;
import lore.strategic.companies.Contracts;
import lore.strategic.companies.LairFights;
import lore.strategic.model.Army;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.World;
import lore.strategic.shared.CompanyRoster;
import org.junit.jupiter.api.Test;

/** Spec 9.2: a company clears a lair, holds unowned land for 24 months and founds a realm. */
class CompanyTest {
	private static final int WASTE = 20;

	@Test
	void clearsALairHoldsTheLandAndFoundsARealm() {
		Fixture f = new Fixture();
		Province waste = f.province(WASTE);
		waste.devastation = 60;
		waste.addSite(new Site(SiteKind.LAIR, 2, 0, World.NONE));
		// Company dice: size d4 = 4 (1400 men), leader mil d4 = 4 (+2 = 6).
		f.dice.rolls(4, 4);
		Realm company = Companies.raise(f.w, waste, 0);
		Army army = CompanyRoster.army(f.w, company);
		int leader = company.ruler;
		company.company.reclaim(WASTE, World.NONE);

		// 1400 against a lair of 1200: edge 1. Attack 10 + mil 6 + 1 against defence 1: a rout, two tiers.
		f.dice.rolls(10, 1);
		LairFights.monthly(f.w);

		assertNull(waste.lair(), "a rout lowers the lair's tier by 2");
		assertEquals(30, waste.devastation, "clearing the lair lowers devastation by 30");
		assertEquals(1330, army.size, "the attacker in a rout loses 5%");
		assertTrue(f.w.log.events().stream().anyMatch(e -> e instanceof Event.LairCleared));

		// 30 -> 27 -> 24 -> 21 -> 18: below 20 in the fourth month, and the company holds.
		for (int month = 0; month < 3; month++) {
			Contracts.monthly(f.w, company);
			assertEquals(CompanyState.RECLAIM, company.company.state);
		}
		Contracts.monthly(f.w, company);
		assertEquals(18, waste.devastation);
		assertEquals(CompanyState.HOLD, company.company.state);

		for (int month = 0; month < 23; month++) {
			Contracts.monthly(f.w, company);
		}
		assertTrue(company.alive, "twenty-three months are not enough");
		Contracts.monthly(f.w, company);

		assertFalse(company.alive);
		Realm founded = f.w.realm(waste.owner);
		assertEquals(RealmKind.KINGDOM, founded.kind);
		assertEquals(leader, founded.ruler);
		assertEquals(company.people, founded.people);
		assertEquals(founded.id, army.realm);
		assertEquals(1, founded.stability);
		assertTrue(waste.cores.contains(founded.id));
	}

	@Test
	void aWinLowersTheLairByOneTier() {
		Fixture f = new Fixture();
		Province waste = f.province(WASTE);
		waste.devastation = 60;
		waste.addSite(new Site(SiteKind.LAIR, 2, 0, World.NONE));
		// 1400 men, leader mil 3: attack 1 + 3 + edge 1 against defence 1 is a margin of 4, a win.
		f.dice.rolls(4, 1);
		Realm company = Companies.raise(f.w, waste, 0);
		company.company.reclaim(WASTE, World.NONE);
		f.dice.rolls(1, 1);

		LairFights.monthly(f.w);

		assertEquals(1, waste.lair().tier());
		assertEquals(60, waste.devastation);
		assertEquals(1260, CompanyRoster.army(f.w, company).size, "the attacker in a win loses 10%");
	}

	@Test
	void aSponsoredCompanyFoundsARealmAlliedToItsSponsor() {
		Fixture f = new Fixture();
		Realm sponsor = f.kingdom(0, 40);
		Province waste = f.province(WASTE);
		Realm company = Companies.raise(f.w, waste, 0);
		company.company.reclaim(WASTE, sponsor.id);

		for (int month = 0; month < 25; month++) {
			Contracts.monthly(f.w, company);
		}

		Realm founded = f.w.realm(waste.owner);
		assertTrue(founded.alliances.contains(sponsor.id));
		assertTrue(sponsor.alliances.contains(founded.id));
	}
}
