package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Realm;
import lore.strategic.model.War;
import lore.strategic.shared.BattleMath;
import lore.strategic.shared.BattleResult;
import lore.strategic.war.Battle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Spec 8.2: the battle rule with scripted dice. */
class BattleTest {
	private static final int FIELD = 10;
	private static final int SIZE = 1000;

	/**
	 * Equal sizes, no leaders, plains, no fort: the margin is the attacker's d10 minus the
	 * defender's. Columns: the two dice, the expected row, and the men each side has left of 1000.
	 */
	@ParameterizedTest
	@CsvSource({"7, 1, ATTACKER_ROUTS, 950, 600", "10, 1, ATTACKER_ROUTS, 950, 600", "3, 1, ATTACKER_WINS, 900, 800",
			"6, 1, ATTACKER_WINS, 900, 800", "2, 1, STANDOFF, 900, 900", "1, 1, STANDOFF, 900, 900",
			"1, 2, STANDOFF, 900, 900", "1, 3, DEFENDER_WINS, 800, 900", "1, 6, DEFENDER_WINS, 800, 900",
			"1, 7, DEFENDER_ROUTS, 600, 950", "1, 10, DEFENDER_ROUTS, 600, 950"})
	void eachMarginBandGivesItsRow(
		int attackDie, int defenceDie, BattleResult row, int attackerLeft, int defenderLeft) {
		Fixture f = new Fixture();
		Realm a = f.kingdom(0, 0);
		Realm d = f.kingdom(0, 47);
		War war = f.war(a, d);
		Army defender = f.army(d, SIZE, FIELD);
		Army attacker = f.army(a, SIZE, FIELD);
		attacker.arrival = 1;
		f.dice.rolls(attackDie, defenceDie);

		BattleResult result = Battle.fight(f.w, f.province(FIELD), List.of(attacker), List.of(defender), war);

		assertEquals(row, result);
		assertEquals(attackerLeft, attacker.size);
		assertEquals(defenderLeft, defender.size);
	}

	@Test
	void theEdgeTermForSizesTwoToOneIsPlusThree() {
		assertEquals(3, BattleMath.edge(2000, 1000));
		assertEquals(-3, BattleMath.edge(1000, 2000));
		assertEquals(0, BattleMath.edge(1000, 1000));
		assertEquals(9, BattleMath.edge(100000, 100));
	}

	/**
	 * Province 0 is a corner: its neighbours are 1 and 8. Neither is the loser's, and both hold
	 * hostile armies.
	 */
	@Test
	void aLoserWithNowhereToGoIsDestroyed() {
		Fixture f = new Fixture();
		Realm a = f.kingdom(0, 20);
		Realm d = f.kingdom(0, 47);
		War war = f.war(a, d);
		Army loser = f.army(d, SIZE, 0);
		Army winner = f.army(a, SIZE, 0);
		winner.arrival = 1;
		f.army(a, SIZE, 1);
		f.army(a, SIZE, 8);
		f.dice.rolls(10, 1);

		Battle.fight(f.w, f.province(0), List.of(winner), List.of(loser), war);

		assertFalse(f.w.armies.contains(loser));
		assertTrue(f.w.armies.contains(winner));
	}

	@Test
	void aLoserRetreatsToOpenGround() {
		Fixture f = new Fixture();
		Realm a = f.kingdom(0, 20);
		Realm d = f.kingdom(0, 47);
		War war = f.war(a, d);
		Army loser = f.army(d, SIZE, 0);
		Army winner = f.army(a, SIZE, 0);
		winner.arrival = 1;
		f.army(a, SIZE, 1);
		f.dice.rolls(10, 1);

		Battle.fight(f.w, f.province(0), List.of(winner), List.of(loser), war);

		assertEquals(8, loser.province);
		assertEquals(0, winner.province);
	}
}
