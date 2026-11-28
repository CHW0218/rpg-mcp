package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import lore.strategic.diplomacy.Claims;
import lore.strategic.diplomacy.DiplomacyModule;
import lore.strategic.diplomacy.DiplomacyTuning;
import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Module;
import lore.strategic.kernel.RealmAct;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.Cause;
import lore.strategic.model.Claim;
import lore.strategic.model.Event;
import lore.strategic.model.ModKind;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.Season;
import lore.strategic.model.SeededDice;
import lore.strategic.model.Trait;
import lore.strategic.model.Value;
import lore.strategic.model.War;
import lore.strategic.model.Ways;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.people.Legitimacy;
import lore.strategic.provinces.Unrest;
import lore.strategic.shared.Incomes;
import lore.strategic.shared.Opinions;
import lore.strategic.shared.Persons;
import lore.strategic.war.Peace;
import lore.strategic.war.WarModule;
import lore.strategic.war.WarTuning;
import org.junit.jupiter.api.Test;

/** Design stage 9, 5.1 and 5.2. PLAIN stands for a temper that decides nothing here. */
class TemperTest {
	/**
	 * The monthly chance of war, 0.01 for mil 0, is x 1.5 if bold and x 0.6 if cautious. Strength
	 * 1100 against 1000 (1.1) suffices, not if cautious (1.2); against 1222 (0.9) only if bold.
	 */
	@Test
	void boldAndCautiousGoToWar() {
		assertTrue(declares(Trait.PLAIN, 0, 0.0099) && !declares(Trait.PLAIN, 0, 0.01));
		assertTrue(declares(Trait.BOLD, 0, 0.0149) && !declares(Trait.BOLD, 0, 0.015));
		assertTrue(declares(Trait.CAUTIOUS, 0, 0.0059) && !declares(Trait.CAUTIOUS, 0, 0.006));
		assertTrue(declares(Trait.PLAIN, 1000, 0) && !declares(Trait.CAUTIOUS, 1000, 0));
		assertTrue(declares(Trait.BOLD, 1222, 0) && !declares(Trait.PLAIN, 1222, 0));
	}

	/** Design stage 10, section 4: the chance is x 0.25 in winter and x 1.5 in spring. */
	@Test
	void warIsRarerInWinterAndCommonerInSpring() {
		int winter = WarTuning.OPENING_PEACE_MONTHS, spring = winter + 2;
		assertTrue(declares(Trait.PLAIN, 0, 0.0024, winter) && !declares(Trait.PLAIN, 0, 0.0025, winter));
		assertTrue(declares(Trait.PLAIN, 0, 0.0149, spring) && !declares(Trait.PLAIN, 0, 0.0151, spring));
	}

	/**
	 * Over 200 years on five seeds, winter sees fewer than a third of the wars declared in spring.
	 */
	@Test
	void winterSeesFewerThanAThirdOfTheWarsOfSpring() {
		int[] wars = new int[Season.values().length];
		for (long seed = 1; seed <= 5; seed++) {
			Simulation.run(seed, 200, World.NONE).log.events().stream().filter(e -> e instanceof Event.WarDeclared)
					.forEach(e -> wars[Season.of(Math.floorMod(e.month(), WorldTuning.MONTHS_PER_YEAR) + 1)
							.ordinal()]++);
		}
		assertTrue(3 * wars[Season.WINTER.ordinal()] < wars[Season.SPRING.ordinal()], wars[0] + " to " + wars[1]);
	}

	/** A defender 33 behind yields at exhaustion 8, at 11 if proud, at 6 if humble. */
	@Test
	void prideRaisesTheExhaustionAtWhichALeaderYields() {
		assertTrue(yields(Trait.PLAIN, 8) && !yields(Trait.PLAIN, 7.99));
		assertTrue(yields(Trait.PROUD, 11) && !yields(Trait.PROUD, 10.99));
		assertTrue(yields(Trait.HUMBLE, 6) && !yields(Trait.HUMBLE, 5.99));
	}

	/** Income 12 x 1.1 / x 0.92; unrest pressure -4 + 1 / - 1; legitimacy's target 50 - 5 / + 5. */
	@Test
	void graspingAndOpenHandedRule() {
		Trait[] tempers = {Trait.PLAIN, Trait.GRASPING, Trait.OPEN_HANDED};
		int[] income = {12, 13, 11};
		double[] pressure = {-4, -3, -5};
		double[] target = {50, 45, 55};
		for (int i = 0; i < tempers.length; i++) {
			Fixture f = new Fixture();
			f.province(40).prosperity = 10;
			Realm r = ruledBy(f, f.kingdom(0, 40), tempers[i]);
			Incomes.assess(f.w, r);
			assertEquals(income[i], r.income);
			assertEquals(pressure[i], Unrest.pressure(f.w, f.province(40), r, 0));
			Legitimacy.yearly(f.w, r);
			assertEquals(target[i] / 8, r.legitimacy, "an eighth of the way from 0");
		}
	}

	/** The chance to seek an alliance, 0.3, is 0.6 if trusting and 0 if suspicious. */
	@Test
	void trustingAndSuspiciousSeekAlliances() {
		assertTrue(allies(Trait.PLAIN, 0.29) && !allies(Trait.PLAIN, 0.3));
		assertTrue(allies(Trait.TRUSTING, 0.59) && !allies(Trait.TRUSTING, 0.6));
		assertFalse(allies(Trait.SUSPICIOUS, 0));
	}

	/** The chance to press a claim, 0.15, is 0.3 if restless and 0 if content. */
	@Test
	void restlessAndContentPressClaims() {
		assertTrue(claims(Trait.PLAIN, 0.149) && !claims(Trait.PLAIN, 0.15));
		assertTrue(claims(Trait.RESTLESS, 0.299) && !claims(Trait.RESTLESS, 0.3));
		assertFalse(claims(Trait.CONTENT, 0));
	}

	/** A refused call is -40: held by a wrathful ruler -60, by a patient one -28. */
	@Test
	void wrathfulAndPatientHoldGrudges() {
		Trait[] tempers = {Trait.PLAIN, Trait.WRATHFUL, Trait.PATIENT};
		double[] expected = {-40, -60, -28};
		for (int i = 0; i < tempers.length; i++) {
			Fixture f = new Fixture();
			Realm a = ruledBy(f, f.kingdom(0, 0), tempers[i]);
			Realm b = f.kingdom(1, 47);
			a.addModifier(b.id, ModKind.REFUSED_CALL);
			assertEquals(expected[i], Opinions.of(f.w, a.id, b.id), 1e-9);
		}
	}

	/** The zealot chance at crowning, 0.15, is 0.3 for the devout. */
	@Test
	void theDevoutAreZealotsTwiceAsOften() {
		for (Trait t : new Trait[] {Trait.PLAIN, Trait.DEVOUT}) {
			Fixture f = new Fixture();
			Person p = withTemper(f.person(0, 30), t);
			f.dice.draws(0.29);
			Persons.crown(f.w, f.kingdom(0, 10), p);
			assertEquals(t == Trait.DEVOUT, p.zealot);
		}
	}

	/** Ambition d4 - 1, +1 if restless and -1 if content, kept within 0 to 3. */
	@Test
	void restlessAndContentKinAndMarshals() {
		Fixture f = new Fixture();
		f.dice.rolls(2, 2, 4, 1);
		assertEquals(2, Persons.ambition(f.dice, withTemper(f.person(0, 30), Trait.RESTLESS)));
		assertEquals(0, Persons.ambition(f.dice, withTemper(f.person(0, 30), Trait.CONTENT)));
		assertEquals(3, Persons.ambition(f.dice, withTemper(f.person(0, 30), Trait.RESTLESS)));
		assertEquals(0, Persons.ambition(f.dice, withTemper(f.person(0, 30), Trait.CONTENT)));
	}

	@Test
	void aRegencyHasNoTemper() {
		Fixture f = new Fixture();
		Realm r = ruledBy(f, f.kingdom(0, 10), Trait.BOLD);
		assertEquals(0, Persons.side(f.w, r, Trait.BOLD));
		r.regency = true;
		assertEquals(2, Persons.side(f.w, r, Trait.BOLD));
	}

	/** Each people honours the value its law fixes and two more, and scorns two others. */
	@Test
	void theWaysFollowTheLaw() {
		World w = WorldGen.generate(1, World.NONE);
		for (int people = 0; people < WorldTuning.PEOPLES; people++) {
			Ways ways = w.ways[people];
			assertEquals(WorldTuning.LAW_HONOURS[WorldTuning.LAW[people].ordinal()], ways.honours().get(0));
			assertEquals(List.of(3, 2), List.of(ways.honours().size(), ways.scorns().size()));
			assertTrue(ways.scorns().stream().noneMatch(ways.honours()::contains));
		}
	}

	/** A people honouring valour: 0.7 of those with the pair are bold; never both of a pair. */
	@Test
	void theWaysTiltTemper() {
		World w = new World(1, new SeededDice(1), World.NONE);
		w.month = 0;
		w.ways[0] = new Ways(List.of(Value.VALOUR, Value.KIN, Value.LAW), List.of(Value.CRAFT, Value.PIETY));
		int bold = 0;
		int cautious = 0;
		for (int i = 0; i < 2000; i++) {
			Person p = Persons.heir(w, 0, 30);
			assertEquals(3, p.temper.size());
			assertTrue(p.temper.stream().noneMatch(t -> p.temper.contains(Trait.values()[t.ordinal() ^ 1])));
			bold += p.temper.contains(Trait.BOLD) ? 1 : 0;
			cautious += p.temper.contains(Trait.CAUTIOUS) ? 1 : 0;
		}
		assertEquals(0.7, (double) bold / (bold + cautious), 0.05);
	}

	/** Seed 1 with all rulers bold has more wars in 100 years than with all cautious. */
	@Test
	void boldRulersMakeMoreWarsThanCautiousOnes() {
		assertTrue(warsOverACentury(Trait.BOLD) > warsOverACentury(Trait.CAUTIOUS));
	}

	private static int warsOverACentury(Trait forced) {
		World w = WorldGen.generate(1, World.NONE);
		Schedule schedule = Simulation.schedule();
		for (int month = 0; month < 100 * WorldTuning.MONTHS_PER_YEAR; month++) {
			for (Person p : w.persons) {
				p.temper.remove(Trait.values()[forced.ordinal() ^ 1]);
				p.temper.add(forced);
			}
			schedule.month(w);
		}
		return w.stats.warsStarted;
	}

	/**
	 * At month 30, in summer, a kingdom at 9 with 1100 men and a claim on 10 faces a kingdom at 10.
	 */
	private static boolean declares(Trait t, int defenderArmy, double draw) {
		return declares(t, defenderArmy, draw, WarTuning.OPENING_PEACE_MONTHS + Fixture.SUMMER);
	}

	private static boolean declares(Trait t, int defenderArmy, double draw, int month) {
		Fixture f = new Fixture();
		Realm attacker = ruledBy(f, f.kingdom(0, 9), t);
		f.army(f.kingdom(0, 10), defenderArmy, 10);
		attacker.claims.put(10, new Claim(Cause.CLAIM, World.NONE));
		attacker.treasury = 1000;
		f.army(attacker, 1100, 9);
		f.w.month = month;
		f.dice.draws(draw);
		act(new WarModule(), WarTuning.ACT_DECLARE_WAR).attempt(f.w, attacker);
		return !f.w.wars.isEmpty();
	}

	/** A war 33 in the attacker's favour, not yet decisive or long. */
	private static boolean yields(Trait t, double exhaustion) {
		Fixture f = new Fixture();
		Realm attacker = f.kingdom(0, 9);
		Realm defender = ruledBy(f, f.kingdom(0, 40, 1, 10), t);
		War war = f.war(attacker, defender, 10);
		f.occupy(1, attacker);
		defender.exhaustion = exhaustion;
		Peace.consider(f.w, war);
		return !f.w.wars.contains(war);
	}

	/** At 9, threatened by a stronger, resentful kingdom at 10; a willing partner at 30. */
	private static boolean allies(Trait t, double draw) {
		Fixture f = new Fixture();
		Realm r = ruledBy(f, f.kingdom(0, 9), t);
		Realm threat = f.kingdom(1, 10);
		f.kingdom(0, 30);
		f.army(threat, 1000, 10);
		threat.addModifier(r.id, ModKind.REFUSED_CALL);
		f.dice.draws(draw);
		act(new DiplomacyModule(), DiplomacyTuning.ACT_ALLY).attempt(f.w, r);
		return !r.alliances.isEmpty();
	}

	/** A kingdom at 9 whose ruler has dip 3, next to another kingdom at 10. */
	private static boolean claims(Trait t, double draw) {
		Fixture f = new Fixture();
		Realm r = ruledBy(f, f.kingdom(0, 9), t);
		f.w.person(r.ruler).dip = 3;
		f.kingdom(0, 10);
		f.dice.draws(draw);
		Claims.yearly(f.w);
		return !r.claims.isEmpty();
	}

	private static RealmAct act(Module module, int order) {
		Registry registry = new Registry();
		module.install(registry);
		return registry.acts().stream().filter(a -> a.order() == order).findFirst().orElseThrow();
	}

	private static Realm ruledBy(Fixture f, Realm r, Trait t) {
		withTemper(f.w.person(r.ruler), t);
		return r;
	}

	private static Person withTemper(Person p, Trait t) {
		p.temper.add(t);
		return p;
	}
}
