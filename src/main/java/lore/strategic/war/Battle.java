package lore.strategic.war;

import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.BattleMath;
import lore.strategic.shared.BattleResult;
import lore.strategic.shared.Changes;

/** One battle between two sides standing in a province (spec 8.2). */
public final class Battle {
	private Battle() {
	}

	/**
	 * Resolves a battle between two groups of armies in a province; {@code war} is their War, or
	 * null when one side is a horde or rebels. The side that arrived first defends (ties: the side
	 * that controls the province, then the lower realm id). Dice: the attacker's d10, the
	 * defender's d10, then a death roll for each side's leader.
	 */
	public static BattleResult fight(World w, Province p, List<Army> one, List<Army> other, War war) {
		BattleSide first = new BattleSide(w, one);
		BattleSide second = new BattleSide(w, other);
		boolean firstDefends = defends(w, p, first, second);
		BattleSide attacker = firstDefends ? second : first;
		BattleSide defender = firstDefends ? first : second;
		int attack = w.dice.d(WorldTuning.BATTLE_DIE) + attacker.mil() + cohesion(w, war, attacker);
		int defence = w.dice.d(WorldTuning.BATTLE_DIE) + defender.mil() + cohesion(w, war, defender)
				+ p.terrain.defence() + (defender.controls(w, p) ? p.fort : 0);
		BattleResult result = BattleResult.of(attack + BattleMath.edge(attacker.size, defender.size) - defence);
		for (Army a : attacker.armies) {
			a.lastBattle = w.month;
		}
		for (Army a : defender.armies) {
			a.lastBattle = w.month;
		}
		boolean attackerLeaderFalls = leaderFalls(w, attacker, result.deathChance(true));
		boolean defenderLeaderFalls = leaderFalls(w, defender, result.deathChance(false));
		int losses = attacker.losses(result.attackerLoss()) + defender.losses(result.defenderLoss());
		boolean leaderKilled = attackerLeaderFalls || defenderLeaderFalls;
		int event = w.log(event(w, p, result, attacker, defender, losses, leaderKilled));
		attacker.lose(w, result.attackerLoss());
		defender.lose(w, result.defenderLoss());
		if (losses >= WarTuning.BATTLEFIELD_LOSSES) {
			boolean great = losses >= WarTuning.GREAT_BATTLEFIELD_LOSSES;
			int tier = great ? WarTuning.GREAT_BATTLEFIELD_TIER : WarTuning.BATTLEFIELD_TIER;
			p.addSite(new Site(SiteKind.BATTLEFIELD, tier, w.now(), event));
		}
		if (attackerLeaderFalls) {
			leaderDeath(w, p, attacker);
		}
		if (defenderLeaderFalls) {
			leaderDeath(w, p, defender);
		}
		if (war != null) {
			warEffects(w, war, result, attacker, defender);
		}
		if (!result.standoff()) {
			rout(w, result.attackerWon() ? defender : attacker);
		}
		return result;
	}

	/** Step - 3 of the side's leader realm: in a War, the leader of its side (stage 1 spec c.3). */
	private static int cohesion(World w, War war, BattleSide side) {
		int realm = war == null ? side.realm : war.onAttackerSide(side.realm) ? war.attacker : war.defender;
		return w.realm(realm).step - WorldTuning.MIDDLE_STEP;
	}

	private static boolean defends(World w, Province p, BattleSide a, BattleSide b) {
		if (a.arrival != b.arrival) {
			return a.arrival < b.arrival;
		}
		boolean aControls = a.controls(w, p);
		if (aControls != b.controls(w, p)) {
			return aControls;
		}
		return a.realm < b.realm;
	}

	private static Event event(
		World w, Province p, BattleResult result, BattleSide attacker, BattleSide defender, int losses,
		boolean leaderKilled) {
		if (result.standoff()) {
			return new Event.Battle(w.now(), p.id, Event.Outcome.STANDOFF, attacker.realm, defender.realm, losses,
					leaderKilled);
		}
		BattleSide winner = result.attackerWon() ? attacker : defender;
		BattleSide loser = result.attackerWon() ? defender : attacker;
		Event.Outcome outcome = result.rout() ? Event.Outcome.ROUT : Event.Outcome.WIN;
		return new Event.Battle(w.now(), p.id, outcome, winner.realm, loser.realm, losses, leaderKilled);
	}

	/**
	 * The death roll for a side's leader, made before the battle is logged so the event can tell of
	 * it.
	 */
	private static boolean leaderFalls(World w, BattleSide side, double chance) {
		return side.leader != null && side.leader.alive && w.dice.chance(chance);
	}

	/** The leader dies; a realm that the battle itself destroyed has nobody to replace him. */
	private static void leaderDeath(World w, Province p, BattleSide side) {
		w.log(new Event.LeaderKilled(w.now(), side.leader.id, side.leaderRealm, p.id));
		if (w.alive(side.leaderRealm)) {
			Changes.kill(w, w.realm(side.leaderRealm), side.leader);
		} else {
			side.leader.alive = false;
		}
	}

	/**
	 * In a War the battle score moves toward the winner and the losing leader realm gains
	 * exhaustion.
	 */
	private static void warEffects(World w, War war, BattleResult result, BattleSide attacker, BattleSide defender) {
		boolean attackerIsWarAttacker = war.onAttackerSide(attacker.realm);
		Realm attackerLeader = w.realm(attackerIsWarAttacker ? war.attacker : war.defender);
		Realm defenderLeader = w.realm(attackerIsWarAttacker ? war.defender : war.attacker);
		if (result.standoff()) {
			attackerLeader.addExhaustion(result.exhaustion());
			defenderLeader.addExhaustion(result.exhaustion());
			return;
		}
		boolean warAttackerWon = result.attackerWon() == attackerIsWarAttacker;
		int shift = warAttackerWon ? result.scoreShift() : -result.scoreShift();
		war.score = Math.clamp(war.score + shift, -WarTuning.BATTLE_SCORE_MAX, WarTuning.BATTLE_SCORE_MAX);
		(result.attackerWon() ? defenderLeader : attackerLeader).addExhaustion(result.exhaustion());
	}

	/**
	 * The losing armies still in the field retreat; a company that was holding land starts its
	 * count again.
	 */
	private static void rout(World w, BattleSide loser) {
		for (Army a : loser.armies) {
			if (!w.inField(a)) {
				continue;
			}
			Realm r = w.realm(a.realm);
			if (r.company != null && r.company.state == CompanyState.HOLD) {
				r.company.holdMonths = 0;
			}
			Retreat.retreat(w, a);
		}
	}
}
