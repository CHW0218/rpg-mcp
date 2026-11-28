package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import lore.strategic.diplomacy.Claims;
import lore.strategic.model.Cause;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.War;
import lore.strategic.people.PeopleModule;
import lore.strategic.war.Peace;
import lore.strategic.war.PeaceTerms;
import org.junit.jupiter.api.Test;

/** Spec 8.4: peace. Fixture provinces have prosperity 5, so each costs 20; the capital costs 30. */
class PeaceTest {
	/**
	 * The attacker owns 9; the defender owns 1 (adjacent), 10 (adjacent), 17 (adjacent) and its
	 * capital 40.
	 */
	private static final int ATTACKER_HOME = 9;
	private static final int LOW_ID = 1;
	private static final int MIDDLE = 10;
	private static final int TARGET = 17;
	private static final int CAPITAL = 40;

	@Test
	void theBudgetTakesTargetProvincesFirstAndStopsAtTheBudget() {
		Fixture f = new Fixture();
		Realm attacker = f.kingdom(0, ATTACKER_HOME);
		Realm defender = f.kingdom(0, CAPITAL, LOW_ID, MIDDLE, TARGET);
		War war = f.war(attacker, defender, TARGET);
		f.occupy(LOW_ID, attacker);
		f.occupy(MIDDLE, attacker);
		f.occupy(TARGET, attacker);

		PeaceTerms.attackerWins(f.w, war, 45);

		assertEquals(attacker.id, f.province(TARGET).owner, "the target province is taken first");
		assertEquals(attacker.id, f.province(LOW_ID).owner, "then the lowest id that fits");
		assertEquals(defender.id, f.province(MIDDLE).owner, "20 + 20 + 20 exceeds a budget of 45");
		assertEquals(defender.id, f.province(MIDDLE).controller, "provinces not ceded return to their owner");
		assertTrue(f.province(TARGET).cores.contains(attacker.id));
		assertTrue(f.province(TARGET).cores.contains(defender.id));
		assertFalse(f.w.wars.contains(war));
		assertTrue(attacker.underTruce(defender.id, f.w.month + 59));
		assertFalse(attacker.underTruce(defender.id, f.w.month + 60));
		assertEquals(-2, defender.tokens);
		assertEquals(1, attacker.tokens);
	}

	@Test
	void aDefenderLeftWithNothingIsAnnexed() {
		Fixture f = new Fixture();
		Realm attacker = f.kingdom(0, ATTACKER_HOME);
		Realm defender = f.kingdom(0, MIDDLE);
		War war = f.war(attacker, defender, MIDDLE);
		f.occupy(MIDDLE, attacker);

		PeaceTerms.attackerWins(f.w, war, 50);
		PeopleModule.deaths(f.w);

		assertEquals(attacker.id, f.province(MIDDLE).owner);
		assertFalse(defender.alive);
		assertTrue(f.w.log.events().stream().anyMatch(e -> e instanceof Event.Annexed));
		assertTrue(f.w.log.events().stream().anyMatch(e -> e instanceof Event.RealmFell));
	}

	@Test
	void aRealmThatFallsLeavesACourtHoldingItsTreasury() {
		Fixture f = new Fixture();
		Realm fallen = f.kingdom(0, CAPITAL);
		fallen.treasury = 77;
		f.province(CAPITAL).owner = f.kingdom(0, MIDDLE).id;
		PeopleModule.deaths(f.w);
		assertEquals(77, f.province(CAPITAL).sites.getFirst().wealth());
	}

	@Test
	void whitePeaceAfterFortyEightMonths() {
		Fixture f = new Fixture();
		Realm attacker = f.kingdom(0, ATTACKER_HOME);
		Realm defender = f.kingdom(0, CAPITAL);
		War war = f.war(attacker, defender);

		f.w.month = 47;
		Peace.monthly(f.w);
		assertTrue(f.w.wars.contains(war), "a drawn war goes on before month 48");

		f.w.month = 48;
		Peace.monthly(f.w);
		assertFalse(f.w.wars.contains(war));
		Event.Peace peace = assertInstanceOf(Event.Peace.class, f.w.log.events().get(f.w.log.size() - 1));
		assertEquals(Event.Terms.WHITE, peace.terms());
		assertEquals(0, attacker.tokens);
		assertEquals(0, defender.tokens);
	}

	@Test
	void occupationAndBattlesMakeTheWarScore() {
		Fixture f = new Fixture();
		Realm attacker = f.kingdom(0, ATTACKER_HOME);
		Realm defender = f.kingdom(0, CAPITAL, LOW_ID, MIDDLE, TARGET);
		War war = f.war(attacker, defender);
		f.occupy(TARGET, attacker);
		war.score = 4;

		assertEquals(25.0, Peace.occupationScore(f.w, war), "one of four equal provinces");
		assertEquals(29.0, Peace.warScore(f.w, war));
	}

	/** Design D rule 2: a lost core expires after 600 months, or 1800 among its own people. */
	@Test
	void aLostCoreLastsSixHundredMonthsAmongAnotherPeopleAndEighteenHundredAmongItsOwn() {
		Fixture f = new Fixture();
		Realm holder = f.kingdom(0, MIDDLE);
		Realm stranger = f.kingdom(1, CAPITAL);
		Realm kin = f.kingdom(0, TARGET);
		f.province(MIDDLE).ownerSince = 0;
		f.province(MIDDLE).cores.addAll(List.of(stranger.id, kin.id));

		int[] months = {599, 600, 1799, 1800};
		List<Set<Integer>> left = List.of(Set.of(holder.id, stranger.id, kin.id), Set.of(holder.id, kin.id),
				Set.of(holder.id, kin.id), Set.of(holder.id));
		for (int i = 0; i < months.length; i++) {
			f.w.month = months[i];
			Claims.yearly(f.w);
			assertEquals(left.get(i), f.province(MIDDLE).cores, "at month " + months[i]);
		}
	}

	/** Design D rule 3: subjugation at 60 annexes a realm of 2 provinces; one of 3 pays tribute. */
	@Test
	void aSubjugatedRealmOfTwoProvincesIsAnnexedAndOneOfThreeBecomesATributary() {
		Fixture f = new Fixture();
		Realm attacker = f.kingdom(0, ATTACKER_HOME);
		Realm small = f.kingdom(0, LOW_ID, MIDDLE);
		Realm large = f.kingdom(0, CAPITAL, TARGET, 30);

		PeaceTerms.attackerWins(f.w, f.w.newWar(attacker.id, small.id, Cause.SUBJUGATE, List.of()), 60);
		PeaceTerms.attackerWins(f.w, f.w.newWar(attacker.id, large.id, Cause.SUBJUGATE, List.of()), 60);

		assertEquals(attacker.id, f.province(MIDDLE).owner);
		assertEquals(new Event.Annexed(0, attacker.id, small.id), f.w.log.events().get(0));
		assertEquals(attacker.id, large.overlord);
		Event.Peace peace = assertInstanceOf(Event.Peace.class, f.w.log.events().get(1));
		assertEquals(Event.Terms.TRIBUTE, peace.terms());
	}
}
