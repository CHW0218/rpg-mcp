package lore.strategic.shared;

import lore.strategic.model.WorldTuning;

/**
 * The five rows of the battle table (spec 8.2), with each side's loss as a fraction of its size.
 */
public enum BattleResult {
	ATTACKER_ROUTS(WorldTuning.ROUT_WINNER_LOSS, WorldTuning.ROUT_LOSER_LOSS),
	ATTACKER_WINS(WorldTuning.WIN_WINNER_LOSS, WorldTuning.WIN_LOSER_LOSS),
	STANDOFF(WorldTuning.STANDOFF_LOSS, WorldTuning.STANDOFF_LOSS),
	DEFENDER_WINS(WorldTuning.WIN_LOSER_LOSS, WorldTuning.WIN_WINNER_LOSS),
	DEFENDER_ROUTS(WorldTuning.ROUT_LOSER_LOSS, WorldTuning.ROUT_WINNER_LOSS);

	private final double attackerLoss;
	private final double defenderLoss;

	BattleResult(double attackerLoss, double defenderLoss) {
		this.attackerLoss = attackerLoss;
		this.defenderLoss = defenderLoss;
	}

	/**
	 * The row for a margin: 6 or more routs, 2 to 5 wins, -1 to 1 is a stand-off, and the mirror
	 * below.
	 */
	public static BattleResult of(int margin) {
		if (margin >= WorldTuning.ROUT_MARGIN) {
			return ATTACKER_ROUTS;
		}
		if (margin >= WorldTuning.WIN_MARGIN) {
			return ATTACKER_WINS;
		}
		if (margin > -WorldTuning.WIN_MARGIN) {
			return STANDOFF;
		}
		return margin > -WorldTuning.ROUT_MARGIN ? DEFENDER_WINS : DEFENDER_ROUTS;
	}

	public double attackerLoss() {
		return attackerLoss;
	}

	public double defenderLoss() {
		return defenderLoss;
	}

	public boolean attackerWon() {
		return this == ATTACKER_ROUTS || this == ATTACKER_WINS;
	}

	public boolean defenderWon() {
		return this == DEFENDER_ROUTS || this == DEFENDER_WINS;
	}

	public boolean standoff() {
		return this == STANDOFF;
	}

	public boolean rout() {
		return this == ATTACKER_ROUTS || this == DEFENDER_ROUTS;
	}

	/** The chance that a side's leader dies. */
	public double deathChance(boolean attackerSide) {
		if (standoff()) {
			return WorldTuning.STANDOFF_DEATH;
		}
		if (attackerSide == attackerWon()) {
			return WorldTuning.WINNER_DEATH;
		}
		return rout() ? WorldTuning.ROUTED_DEATH : WorldTuning.LOSER_DEATH;
	}

	/** How far a War's battle score moves toward the winner. */
	public int scoreShift() {
		if (standoff()) {
			return 0;
		}
		return rout() ? WorldTuning.ROUT_SCORE : WorldTuning.WIN_SCORE;
	}

	/** Exhaustion added to the losing war leader, or to both leaders in a stand-off. */
	public double exhaustion() {
		if (standoff()) {
			return WorldTuning.STANDOFF_EXHAUSTION;
		}
		return rout() ? WorldTuning.ROUT_EXHAUSTION : WorldTuning.LOSS_EXHAUSTION;
	}
}
