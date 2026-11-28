package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import lore.strategic.companies.Companies;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.gen.WorldGen;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import org.junit.jupiter.api.Test;

/** Code design stage 4, section 2, and stage 10, sections 1 and 4: troubles. */
class TroublesTest {
	private static final int TOWN = 10, ENEMY = 40;
	private static final double JUST = 1e-9;

	@Test
	void banditsComeWithUnrestDevastationAndWarAndAFortHalvesThem() {
		Fixture f = fixture();
		Realm enemy = f.kingdom(0, ENEMY);
		f.war(enemy, f.w.realm(f.province(TOWN).owner));
		Province p = f.province(TOWN);
		p.unrest = 40;
		p.devastation = 40;
		p.fort = 1;
		assertBegins(f, 0, (0.025 + 80 / 500.0 + 0.04) / 2, 1 / 1.125, 3);
	}

	@Test
	void banditsComeHalfAgainAsOftenInAutumn() {
		Fixture f = fixture();
		f.w.month = 9;
		assertBegins(f, 0, 0.025, 1.5 / 1.125, 1);
	}

	@Test
	void beastsComeFromTheDeepWildAndFromLairsTwiceAsOftenInWinter() {
		Fixture f = fixture();
		Province wild = f.province(f.province(TOWN).neighbors[0]);
		wild.peoples[0] = 0;
		wild.peoples[WorldTuning.WILD_PEOPLE] = 100;
		wild.addSite(new Site(SiteKind.LAIR, 2, 0, 0));
		assertBegins(f, 1, 0.02 + 0.06 + 0.06, 2 / 1.25, 3);
	}

	@Test
	void feudsComeWithWealthAndAWeakCourt() {
		Fixture f = fixture();
		f.province(TOWN).prosperity = 8;
		Realm owner = f.w.realm(f.province(TOWN).owner);
		owner.regency = true;
		owner.step = 2;
		assertBegins(f, 2, 0.02 + 0.04, 1, 3);
	}

	@Test
	void banditsAndFeudsStirUnrestAndBeastsWasteUpToForty() {
		Fixture f = allThree();
		Province p = f.province(TOWN);
		assertEquals(List.of(2, 1, 2), Troubles.of(p).stream().map(Trouble::severity).toList());
		Troubles.monthly(f.w);
		assertEquals(40 + 2 * (0.5 * 2 + 0.5 * 2), p.unrest, "the month they began and this one");
		assertEquals(0.6, p.devastation, JUST);
		p.devastation = 39.9;
		Troubles.monthly(f.w);
		assertEquals(40.0, p.devastation);
	}

	@Test
	void troublesEndByChanceAfterAYearAndBanditsSoonerWithAnArmy() {
		Fixture f = allThree();
		f.army(f.w.realm(f.province(TOWN).owner), 500, TOWN);
		f.w.month = 11;
		Troubles.yearly(f.w);
		assertEquals(3, Troubles.of(f.province(TOWN)).size(), "not before 12 months");
		f.w.month = 12;
		f.dice.draws(0.75 - JUST, 0.35 - JUST, 0.45 - JUST);
		Troubles.yearly(f.w);
		assertEquals(List.of(Event.Ending.ARMY, Event.Ending.FADED, Event.Ending.FADED), endings(f));
	}

	@Test
	void anIdleCompanyWithinSixRoadDaysEndsATroubleAndTheOwnerPaysIt() {
		Fixture f = allThree();
		Realm owner = f.w.realm(f.province(TOWN).owner);
		owner.treasury = 500;
		// Plains in January: three road days a step. One company is two steps off, the other three.
		Companies.raise(f.w, f.province(TOWN + 3), 0);
		Realm near = Companies.raise(f.w, f.province(TOWN + 2), 0);
		f.w.month = 12;
		f.dice.draws(0.4 + 0.25 - JUST, 0.35 + 0.25, 0.45 - JUST);
		Troubles.yearly(f.w);
		assertEquals(List.of(Event.Ending.COMPANY, Event.Ending.FADED), endings(f));
		assertEquals(List.of(TroubleKind.BEASTS), Troubles.of(f.province(TOWN)).stream().map(Trouble::kind).toList());
		assertEquals(near.id, f.w.log.events().stream().filter(e -> e instanceof Event.TroubleEnded).findFirst()
				.map(Event::company).orElseThrow());
		assertEquals(500 - 40 * 3, owner.treasury, "bandits of severity 2: 40 gp for each point and one");
		assertEquals(40 * 3, near.treasury);
	}

	@Test
	void aNewOwnerEndsAFeudAndNoOwnerEndsAll() {
		Fixture f = allThree();
		f.w.month = 1;
		f.province(TOWN).ownerSince = 1;
		Troubles.monthly(f.w);
		assertEquals(List.of(TroubleKind.BANDITS, TroubleKind.BEASTS),
				Troubles.of(f.province(TOWN)).stream().map(Trouble::kind).toList());
		f.province(TOWN).owner = World.NONE;
		Troubles.monthly(f.w);
		assertEquals(List.of(), Troubles.of(f.province(TOWN)));
	}

	/**
	 * The loop is bounded: never more than 25 standing, and between 5 and 15 on average over a run.
	 */
	@Test
	void twoHundredYearsKeepTheTroublesBounded() {
		for (long seed = 1; seed <= 5; seed++) {
			World w = WorldGen.generate(seed, World.NONE);
			Schedule schedule = Simulation.schedule();
			int sum = 0;
			int years = 0;
			for (int m = 0; m < 200 * WorldTuning.MONTHS_PER_YEAR; m++) {
				schedule.month(w);
				if (w.month >= 10 * WorldTuning.MONTHS_PER_YEAR && w.monthOfYear() == 1) {
					int standing = 0;
					for (Province p : w.provinces) {
						standing += Troubles.of(p).size();
					}
					assertEquals(true, standing <= 25, "seed " + seed + ", month " + w.month + ": " + standing);
					sum += standing;
					years++;
				}
			}
			double mean = (double) sum / years;
			assertEquals(true, mean >= 5 && mean <= 15, "seed " + seed + ": " + mean + " standing on average");
		}
	}

	/** A kingdom of one province at month 0. */
	private static Fixture fixture() {
		Fixture f = new Fixture();
		f.kingdom(0, TOWN);
		return f;
	}

	/**
	 * The trouble of the kind begins in a month just under a twelfth of its yearly chance times the
	 * season's factor over the year's mean of them (bandits 1.125, beasts 1.25), with that
	 * severity, and not at it.
	 */
	private static void assertBegins(Fixture f, int kind, double yearly, double season, int severity) {
		double[] draws = {1, 1, 1};
		draws[kind] = yearly / WorldTuning.MONTHS_PER_YEAR * season;
		f.dice.draws(draws);
		Troubles.monthly(f.w);
		assertEquals(List.of(), Troubles.of(f.province(TOWN)));
		draws[kind] -= JUST;
		f.dice.draws(draws);
		Troubles.monthly(f.w);
		assertEquals(List.of(new Trouble(TroubleKind.values()[kind], f.w.month, severity)),
				Troubles.of(f.province(TOWN)));
	}

	/**
	 * Bandits of severity 2 (unrest 40), beasts of 1, a feud of 2 (prosperity 8), all at month 0.
	 */
	private static Fixture allThree() {
		Fixture f = fixture();
		f.province(TOWN).unrest = 40;
		f.province(TOWN).prosperity = 8;
		f.dice.draws(0, 0, 0);
		Troubles.monthly(f.w);
		return f;
	}

	private static List<Event.Ending> endings(Fixture f) {
		return f.w.log.events().stream().filter(e -> e instanceof Event.TroubleEnded)
				.map(e -> ((Event.TroubleEnded) e).by()).toList();
	}
}
