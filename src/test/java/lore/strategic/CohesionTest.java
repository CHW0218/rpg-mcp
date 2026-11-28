package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.SeededDice;
import lore.strategic.people.Cohesion;
import lore.strategic.people.Legitimacy;
import lore.strategic.people.Pretenders;
import lore.strategic.shared.BattleResult;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Incomes;
import lore.strategic.war.Battle;
import org.junit.jupiter.api.Test;

/** Stage 1 spec c.6: cohesion by rank. */
class CohesionTest {
	/** Provinces two steps apart, so no realm touches another. */
	private static final int[] APART = {0, 2, 4, 6, 16, 18, 20, 22, 32, 34};

	/**
	 * One-province realms whose legitimacy rises with their id, so the last ranks first; every roll
	 * fires. Returns the tokens in order of id.
	 */
	private static int[] tokensAfterRanking(int n) {
		Fixture f = new Fixture();
		List<Realm> realms = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			realms.add(f.kingdom(0, APART[i]));
			realms.get(i).legitimacy = 10 * i;
		}
		f.dice.draws(new double[n]);
		Cohesion.yearly(f.w);
		return realms.stream().mapToInt(r -> r.tokens).toArray();
	}

	@Test
	void theTopAndBottomThirdsMoveAndTheMiddleNever() {
		assertArrayEquals(new int[] {-1, -1, -1, -1, 0, 0, 1, 1, 1, 1}, tokensAfterRanking(10), "k = 4");
		assertArrayEquals(new int[] {-1, -1, -1, 0, 0, 0, 1, 1, 1}, tokensAfterRanking(9), "k = 3");
		assertArrayEquals(new int[] {-1, -1, 1, 1}, tokensAfterRanking(4), "k = 2");
		assertArrayEquals(new int[] {0, 0}, tokensAfterRanking(2), "fewer than 3 realms do not rank");
	}

	@Test
	void fiveTokensChangeAStepAndHalveTheCountedAge() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 10);
		r.tokens = 4;
		r.countedAge = 9;
		Changes.tokens(f.w, r, 1);
		assertEquals(4, r.step);
		assertEquals(0, r.tokens);
		assertEquals(4, r.countedAge);
		assertInstanceOf(Event.Rose.class, f.w.log.events().get(f.w.log.size() - 1));
		r.tokens = -4;
		assertEquals(-1, r.addTokens(-3), "a bankruptcy at -4 tokens");
		assertEquals(0, r.tokens);
		assertEquals(2, r.countedAge);
		r.step = 5;
		r.tokens = 4;
		assertEquals(0, r.addTokens(1));
		assertEquals(4, r.tokens, "at step 5 tokens stop at +4");
		r.step = 1;
		r.tokens = -4;
		assertEquals(0, r.addTokens(-2));
		assertEquals(-5, r.tokens, "at step 1 tokens stop at -5");
	}

	/** Design C section 7: legitimacy / 20 + 3 x exposed share - 4 x gained share - age / 15. */
	@Test
	void vigourIsStrengthLessBurdenAndSizeIsNoPartOfIt() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 40);
		r.legitimacy = 60;
		r.countedAge = 30;
		assertEquals(4.0, Cohesion.vigour(f.w, r), 1e-9, "60/20 + 3 x 1/1 - 0 - 30/15");
		f.province(40).ownerSince = f.w.now();
		assertEquals(0.0, Cohesion.vigour(f.w, r), 1e-9, "a province gained this year costs 4 x 1/1");
	}

	@Test
	void countedAgeDoesNotGrowBeforeThePeak() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 8, 9, 10, 11, 12, 13, 14);
		Cohesion.yearly(f.w);
		assertEquals(0, r.countedAge, "seven provinces at step 3");
		f.province(15).owner = r.id;
		Cohesion.yearly(f.w);
		assertTrue(r.pastPeak);
		assertEquals(1, r.countedAge, "the eighth province");
	}

	/**
	 * Each line of c.3, by hand; the war precondition is package-private and is not reached here.
	 */
	@Test
	void eachEffectOfTheStep() {
		Fixture f = new Fixture();
		Realm a = f.kingdom(0, 0);
		Realm d = f.kingdom(0, 47);
		Army attacker = f.army(a, 1000, 10);
		attacker.arrival = 1;
		a.step = 5;
		f.dice.rolls(2, 1);
		BattleResult result = Battle.fight(f.w, f.province(10), List.of(attacker), List.of(f.army(d, 1000, 10)),
				f.war(a, d));
		assertEquals(BattleResult.ATTACKER_WINS, result, "a standoff by 2 - 1, won by step 5's +2");

		Incomes.assess(f.w, a);
		assertEquals(1500, a.maxManpower, "250 x 5 x 1.2");
		d.step = 1;
		Incomes.assess(f.w, d);
		assertEquals(1000, d.maxManpower, "250 x 5 x 0.8");

		a.legitimacy = 0;
		Legitimacy.yearly(f.w, a);
		assertEquals(7.5, a.legitimacy, "an eighth of the way to 50 + 5 x 2");

		d.generals.add(f.person(0, 30).id);
		f.w.person(d.generals.get(0)).ambition = 2;
		f.dice.draws(0.15);
		Pretenders.roll(f.w, d, 0.1, false);
		assertEquals(1, f.w.stats.fired[1], "0.1 doubled at step 1 passes a draw of 0.15");
	}

	/**
	 * Provinces 8 to 12 in a row, capital 8; a kinsman holds 13. Then a realm of 8, 9, 10, 11, 16
	 * and 17 falls apart: 10, 11 and 17 lie two or more steps out.
	 */
	@Test
	void theEdgeTakesTheFarthestAndPrefersKinAndFallingApartKeepsTheCore() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, 8, 9, 10, 11, 12);
		Realm kin = f.kingdom(0, 13);
		r.step = 2;
		f.dice.draws(0.0);
		Cohesion.yearly(f.w);
		assertEquals(kin.id, f.province(12).owner);
		assertTrue(f.province(12).cores.contains(kin.id));
		assertEquals(r.id, f.province(11).owner);

		Fixture g = new Fixture();
		Realm s = g.kingdom(0, 8, 9, 10, 11, 16, 17);
		s.step = 1;
		s.tokens = -5;
		s.countedAge = 7;
		Cohesion.yearly(g.w);
		for (int kept : new int[] {8, 9, 16}) {
			assertEquals(s.id, g.province(kept).owner, "the capital and its neighbours stay");
		}
		Realm town = g.w.realm(g.province(11).owner);
		assertEquals(RealmKind.CITY, town.kind, "the farthest leaves first and stands alone");
		assertEquals(town.id, g.province(10).owner, "then 10 goes over to its kin, the new town");
		assertEquals(RealmKind.CITY, g.w.realm(g.province(17).owner).kind);
		assertEquals(4, town.step);
		assertEquals(3, s.step);
		assertEquals(0, s.tokens);
		assertEquals(3, s.countedAge);
		assertEquals(240, s.crisisUntil);
	}

	@Test
	void tenAlikeRealmsDoNotAllEndOnOneStep() {
		Fixture f = new Fixture();
		f.w.dice = new SeededDice(1);
		List<Realm> realms = new ArrayList<>();
		for (int at : APART) {
			realms.add(f.kingdom(0, at));
		}
		for (int year = 0; year < 100; year++) {
			f.w.month += 12;
			Cohesion.yearly(f.w);
		}
		assertTrue(realms.stream().mapToInt(r -> r.step).distinct().count() > 1);
	}
}
