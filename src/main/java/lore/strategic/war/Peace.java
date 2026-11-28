package lore.strategic.war;

import java.util.ArrayList;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Persons;

/** Tick step 9 (spec 8.4): the war score and when a war ends. */
public final class Peace {
	private Peace() {
	}

	public static void monthly(World w) {
		for (War war : new ArrayList<>(w.wars)) {
			if (w.wars.contains(war) && w.month - war.start >= WarTuning.PEACE_MIN_MONTHS) {
				consider(w, war);
			}
		}
	}

	/**
	 * Ends the war if the attacker has won, the defender has won, or neither can: in that order.
	 */
	public static void consider(World w, War war) {
		Realm attacker = w.realm(war.attacker);
		if (attacker.pretenderOf != World.NONE) {
			return; // a civil war ends by its own rules (stage 1 spec b.7)
		}
		double score = warScore(w, war);
		int age = w.month - war.start;
		Realm defender = w.realm(war.defender);
		boolean longWar = age >= WarTuning.LONG_WAR_MONTHS;
		if (score >= WarTuning.WIN_SCORE_MIN
				&& (score >= WarTuning.DECISIVE_SCORE || longWar || defender.exhaustion >= yields(w, defender))) {
			PeaceTerms.attackerWins(w, war, score);
		} else if (score <= -WarTuning.WIN_SCORE_MIN
				&& (score <= -WarTuning.DECISIVE_SCORE || longWar || attacker.exhaustion >= yields(w, attacker))) {
			PeaceTerms.defenderWins(w, war, -score);
		} else if ((age >= WarTuning.WHITE_PEACE_MONTHS && Math.abs(score) < WarTuning.WIN_SCORE_MIN)
				|| (attacker.exhaustion >= WarTuning.WHITE_PEACE_EXHAUSTION
						&& defender.exhaustion >= WarTuning.WHITE_PEACE_EXHAUSTION)) {
			PeaceTerms.whitePeace(w, war);
		} else if (age >= WarTuning.STALEMATE_MONTHS && Math.abs(score) < WarTuning.WIN_SCORE_MIN) {
			// Spec 17.9: a stalemate ends by chance, sooner the wearier the two leaders are.
			double weariness = (attacker.exhaustion + defender.exhaustion) / WorldTuning.HALF;
			if (weariness > 0 && w.dice.chance(WarTuning.STALEMATE_CHANCE * weariness)) {
				PeaceTerms.whitePeace(w, war);
			}
		}
	}

	/** The exhaustion at which a losing leader accepts defeat: 8, +3 if proud, -2 if humble. */
	private static double yields(World w, Realm r) {
		return WarTuning.WEARY_EXHAUSTION + WarTuning.YIELD_TEMPER[Persons.side(w, r, Trait.PROUD)];
	}

	/** clamp(occupation score + battle score, -100, 100). */
	public static double warScore(World w, War war) {
		return Math.clamp(occupationScore(w, war) + war.score, -WarTuning.WAR_SCORE_MAX, WarTuning.WAR_SCORE_MAX);
	}

	/**
	 * 100 x (prosperity of defender-side provinces the attacker side controls - prosperity of
	 * attacker-side provinces the defender side controls) / prosperity of all defender-side
	 * provinces, clamped to +-70. Zero if the defender side has no land.
	 */
	public static double occupationScore(World w, War war) {
		int taken = 0;
		int lost = 0;
		int all = 0;
		for (Province p : w.provinces) {
			if (war.onDefenderSide(p.owner)) {
				all += p.prosperity;
				if (war.onAttackerSide(p.controller)) {
					taken += p.prosperity;
				}
			} else if (war.onAttackerSide(p.owner) && war.onDefenderSide(p.controller)) {
				lost += p.prosperity;
			}
		}
		if (all == 0) {
			return 0;
		}
		double score = WarTuning.OCCUPATION_SCALE * (taken - lost) / all;
		return Math.clamp(score, -WarTuning.OCCUPATION_MAX, WarTuning.OCCUPATION_MAX);
	}
}
