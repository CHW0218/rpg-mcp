package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import lore.strategic.economy.Economy;
import lore.strategic.model.Army;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.WorldTuning;
import lore.strategic.people.Stability;
import lore.strategic.provinces.Devastation;
import lore.strategic.provinces.Unrest;
import lore.strategic.shared.Armies;
import lore.strategic.shared.Incomes;
import lore.strategic.shared.Reach;
import lore.strategic.shared.Realms;
import lore.strategic.war.Sieges;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Spec 17.13: tests of the loops, each on a small world built by hand. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class LoopTest {
	private static final int TOWN = 10;
	private static final int TEN_YEARS = 120;

	/**
	 * The scripted dice let no chance fire, so the kingdom is left alone: no settling, no deaths,
	 * no incursions. "Everywhere" is read as everywhere in the kingdom; unowned land rests at
	 * devastation 40 by rule 17.2.
	 */
	@Test
	void aloneAtPeaceARealmSettles() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 11, 10, 12, 3, 19);
		r.stability = 1;
		f.army(r, 3000, 11);

		for (int month = 0; month < 50 * WorldTuning.MONTHS_PER_YEAR; month++) {
			Simulation.schedule().month(f.w);
			assertTrue(r.treasury <= 60 * r.income,
					"month " + f.w.month + ": treasury " + r.treasury + " against " + "an income of " + r.income);
		}

		assertEquals(5, Realms.owned(f.w, r.id).size());
		for (Province p : Realms.owned(f.w, r.id)) {
			assertTrue(p.devastation < 1, "devastation " + p.devastation);
			assertTrue(p.unrest < 5, "unrest " + p.unrest);
		}
		int army = Armies.total(f.w, r.id);
		int target = Economy.standingTarget(r);
		assertTrue(Math.abs(army - target) <= 250, "army " + army + " against a standing target of " + target);
	}

	/**
	 * An army too small to besiege stands in an enemy province and loots on arrival and every 6th
	 * month.
	 */
	@Test
	void lootedLandNeverPassesEightyDevastation() {
		Fixture f = new Fixture();
		Province town = lootedForTenYears(f);

		assertTrue(town.devastation > 0);
		assertTrue(f.worst <= 80, "devastation reached " + f.worst);
	}

	/**
	 * Stage 1 spec b.9 item 3: a realm's armies standing in one province with no orders become one.
	 */
	@Test
	void armiesInOneProvinceMerge() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, TOWN);
		Army first = f.army(r, 500, TOWN);
		Army second = f.army(r, 300, TOWN);
		Army moving = f.army(r, 200, TOWN);
		Army stranger = f.army(f.kingdom(0, 40), 400, TOWN);
		first.leader = f.person(0, 30).id;
		Person bold = f.person(0, 30);
		bold.mil = 4;
		second.leader = bold.id;
		moving.orderTo(11);

		Armies.merge(f.w);

		assertEquals(List.of(first, moving, stranger), f.w.armiesAt(TOWN));
		assertEquals(800, first.size);
		assertEquals(bold.id, first.leader, "the best mil leads");
	}

	@Test
	void lootedLandFallsBelowTenWithinTenYearsOnceTheArmyLeaves() {
		Fixture f = new Fixture();
		Province town = lootedForTenYears(f);
		f.w.removeArmy(f.w.armies.get(0));

		for (int month = 0; month < TEN_YEARS; month++) {
			f.w.month++;
			Devastation.monthly(f.w);
		}

		assertTrue(town.devastation < 10, "devastation " + town.devastation);
	}

	private static Province lootedForTenYears(Fixture f) {
		Realm looter = f.kingdom(0, 0);
		Realm owner = f.kingdom(0, 47, TOWN);
		f.war(looter, owner);
		Province town = f.province(TOWN);
		f.army(looter, 200, TOWN);
		for (int month = 0; month < TEN_YEARS; month++) {
			f.w.month++;
			Devastation.monthly(f.w);
			f.worst = Math.max(f.worst, town.devastation);
		}
		return town;
	}

	@Test
	void aSackSaturates() {
		assertEquals(30.0, devastationAfterSack(0), "a sack at devastation 0 adds 30");
		assertEquals(65.0, devastationAfterSack(50), "a sack at devastation 50 adds 15");
	}

	private static double devastationAfterSack(double before) {
		Fixture f = new Fixture();
		Realm attacker = f.kingdom(0, 0);
		Realm defender = f.kingdom(0, 47, TOWN);
		f.war(attacker, defender);
		Province town = f.province(TOWN);
		town.devastation = before;
		f.army(attacker, 1000, TOWN);
		Sieges.step(f.w, town);
		Sieges.step(f.w, town);
		assertEquals(attacker.id, town.controller);
		return town.devastation;
	}

	/**
	 * The two rulers are alike: adults of legitimacy 0 and adm 0, so the small realm's target is 1;
	 * 13 provinces lower it by floor(5 / 4) (stage 1 spec b.9 item 2).
	 */
	@Test
	void sizeLowersTheStabilityTarget() {
		Fixture f = new Fixture();
		Realm small = f.kingdom(0, 0, 1, 2, 3);
		Realm large = f.kingdom(0, 16, 17, 18, 19, 20, 21, 22, 24, 25, 26, 27, 28, 29);

		assertEquals(1, Stability.target(f.w, small));
		assertEquals(Stability.target(f.w, small) - 1, Stability.target(f.w, large));
	}

	/**
	 * Provinces 8 to 13 lie in a row; 8 is the capital and 13 is five steps from it (b.9 item 1).
	 */
	@Test
	void aProvinceFiveStepsFromItsCapitalYieldsSeventyPercent() {
		Fixture f = new Fixture();
		f.kingdom(0, 8, 9, 10, 11, 12, 13);

		assertEquals(5, Reach.dist(f.w, f.province(13)));
		assertEquals(0.7 * Incomes.provinceIncome(f.w, f.province(8)), Incomes.provinceIncome(f.w, f.province(13)),
				1e-9);
	}

	@Test
	void aRisingComesByChanceNotAtAThreshold() {
		assertEquals(0.02, Unrest.risingChance(100), 1e-12);
		assertEquals(0.005, Unrest.risingChance(50), 1e-12);
		assertEquals(0.0, Unrest.risingChance(0));
	}

	/**
	 * Stability -3 and devastation 100 hold the target at 100; stability 0 and devastation 90 hold
	 * it at 50.
	 */
	@Test
	void theDiceDecideARisingAtTheMonthlyChance() {
		assertTrue(risesWith(-3, 100, 100, 0.0199));
		assertFalse(risesWith(-3, 100, 100, 0.02));
		assertTrue(risesWith(0, 90, 50, 0.0049));
		assertFalse(risesWith(0, 90, 50, 0.005));
		assertFalse(risesWith(3, 0, 0, 0.0), "at unrest 0 a province never rises");
	}

	private static boolean risesWith(int stability, double devastation, double unrest, double draw) {
		Fixture f = new Fixture();
		Realm owner = f.kingdom(0, TOWN);
		owner.stability = stability;
		Province town = f.province(TOWN);
		town.devastation = devastation;
		town.unrest = unrest;
		f.dice.draws(draw);
		Unrest.monthly(f.w);
		boolean rose = !f.w.living(RealmKind.REBELS).isEmpty();
		assertEquals(rose ? 0.0 : unrest, town.unrest, 1e-9, "unrest is held at its target unless the province rises");
		return rose;
	}

	@Test
	void anArmyOverItsStandingTargetStandsDown() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, TOWN);
		r.treasury = 100;
		Army army = f.army(r, 5000, TOWN);

		Economy.realm(f.w, r);

		assertEquals(312, Economy.standingTarget(r), "25% of 250 x prosperity 5");
		assertEquals(4750, army.size, "10% of the excess rounds down to 250, the least that stands down");
		assertEquals(125 + 11, r.manpower, "half return to manpower, and manpower recovers ceil(1250 / 120)");
	}
}
