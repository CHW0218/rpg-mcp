package lore.strategic.war;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Cause;
import lore.strategic.model.Event;
import lore.strategic.model.ModKind;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.shared.Borders;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Wars;

/** The terms of a peace and what every peace does (spec 8.4). */
public final class PeaceTerms {
	private PeaceTerms() {
	}

	/**
	 * Tribute or annexation for SUBJUGATE and THRONE at a high score; otherwise provinces, or
	 * failing that coin.
	 */
	public static void attackerWins(World w, War war, double score) {
		Realm winner = w.realm(war.attacker);
		Realm loser = w.realm(war.defender);
		if (Realms.owned(w, loser.id).size() <= WarTuning.SURRENDER_PROVINCES) {
			annex(w, war, winner, loser); // a realm of one province that loses has nothing to give but itself
			return;
		}
		boolean overlordship = war.cause == Cause.SUBJUGATE || war.cause == Cause.THRONE;
		if (overlordship && score >= WarTuning.TRIBUTE_SCORE) {
			if (Realms.owned(w, loser.id).size() <= WarTuning.ANNEX_MAX_PROVINCES) {
				annex(w, war, winner, loser);
			} else {
				conclude(w, war, loser);
				loser.overlord = winner.id;
				w.log(new Event.Peace(w.now(), Event.Terms.TRIBUTE, winner.id, loser.id, List.of(), 0));
			}
			return;
		}
		List<Province> wanted = wanted(w, war, winner, loser, war.targets);
		List<Province> ceded = affordable(wanted, loser.capital, score);
		int paid = ceded.isEmpty() ? payment(loser, WarTuning.LOSER_PAYMENT_MONTHS) : 0;
		settle(w, war, winner, loser, ceded, paid);
	}

	/**
	 * The attacker pays and loses its claims on the defender; at a score of 50 the defender also
	 * takes provinces it controls, its cores first. {@code score} is the war score from the
	 * defender's side.
	 */
	public static void defenderWins(World w, War war, double score) {
		Realm winner = w.realm(war.defender);
		Realm loser = w.realm(war.attacker);
		int paid = payment(loser, WarTuning.ATTACKER_PAYMENT_MONTHS);
		loser.claims.keySet().removeIf(province -> w.provinces[province].owner == winner.id);
		loser.throneClaims.remove(winner.id);
		List<Province> ceded = List.of();
		if (score >= WarTuning.DECISIVE_SCORE) {
			List<Integer> cores = new ArrayList<>();
			for (Province p : w.provinces) {
				if (p.cores.contains(winner.id)) {
					cores.add(p.id);
				}
			}
			ceded = affordable(wanted(w, war, winner, loser, cores), loser.capital, score);
		}
		settle(w, war, winner, loser, ceded, paid);
	}

	public static void whitePeace(World w, War war) {
		conclude(w, war, null);
		w.log(new Event.Peace(w.now(), Event.Terms.WHITE, war.attacker, war.defender, List.of(), 0));
	}

	/**
	 * The loser's provinces the winner's side controls, in the order they are taken: the preferred
	 * ones first, then the others adjacent to the winner's land, each group in ascending id.
	 */
	static List<Province> wanted(World w, War war, Realm winner, Realm loser, List<Integer> preferred) {
		List<Province> first = new ArrayList<>();
		List<Province> rest = new ArrayList<>();
		for (Province p : w.provinces) {
			if (p.owner != loser.id || !war.sameSide(winner.id, p.controller)) {
				continue;
			}
			if (preferred.contains(p.id)) {
				first.add(p);
			} else if (Borders.adjacentTo(w, winner.id, p.id)) {
				rest.add(p);
			}
		}
		first.addAll(rest);
		return first;
	}

	/**
	 * The budget rule: provinces are taken in order while they fit; a province costs 4 x
	 * prosperity, +10 for the loser's capital. Taking stops at the first province the remaining
	 * budget cannot pay for.
	 */
	public static List<Province> affordable(List<Province> wanted, int loserCapital, double budget) {
		List<Province> taken = new ArrayList<>();
		double left = budget;
		for (Province p : wanted) {
			int cost = WarTuning.PROVINCE_COST * p.prosperity + (p.id == loserCapital ? WarTuning.CAPITAL_COST : 0);
			if (cost > left) {
				break;
			}
			left -= cost;
			taken.add(p);
		}
		return taken;
	}

	/** min(treasury, months x income) if positive, else nothing. */
	private static int payment(Realm loser, int months) {
		return Math.max(0, Math.min(loser.treasury, months * loser.income));
	}

	/** Applies cessions and payment; a loser left with nothing is annexed. */
	private static void settle(World w, War war, Realm winner, Realm loser, List<Province> ceded, int paid) {
		if (!ceded.isEmpty() && ceded.size() == Realms.owned(w, loser.id).size()) {
			annex(w, war, winner, loser);
			return;
		}
		conclude(w, war, loser);
		loser.treasury -= paid;
		winner.treasury += paid;
		List<Integer> ids = new ArrayList<>();
		for (Province p : ceded) {
			gain(w, p, winner);
			loser.addModifier(winner.id, ModKind.TOOK_PROVINCE);
			ids.add(p.id);
		}
		Event.Terms terms = !ids.isEmpty() ? Event.Terms.PROVINCES : paid > 0 ? Event.Terms.PAID : Event.Terms.WHITE;
		w.log(new Event.Peace(w.now(), terms, winner.id, loser.id, ids, paid));
	}

	/**
	 * The winner takes every province the loser owns; the loser falls in the tick's realm-death
	 * step.
	 */
	private static void annex(World w, War war, Realm winner, Realm loser) {
		conclude(w, war, loser);
		for (Province p : Realms.owned(w, loser.id)) {
			gain(w, p, winner);
		}
		w.log(new Event.Annexed(w.now(), winner.id, loser.id));
	}

	/**
	 * The winner gains a province and a core on it, and every other KINGDOM and CITY within 3 steps
	 * of the province resents the conquest (spec 17.8).
	 */
	private static void gain(World w, Province p, Realm winner) {
		Changes.owner(w, p, winner.id);
		p.cores.add(winner.id);
		for (Realm r : w.landed()) {
			if (r.id != winner.id && Borders.distanceToLand(w, r.id, p.id) <= WarTuning.AGGRESSION_RANGE) {
				r.addModifier(winner.id, ModKind.AGGRESSION);
			}
		}
	}

	/**
	 * On any peace: occupied provinces return to their owners, sieges between the sides end, every
	 * pair across the sides takes a truce, the loser loses 2 tokens and the winner gains 1 (stage 1
	 * spec c.2), leaders remember the allies who fought, and company war contracts end.
	 */
	private static void conclude(World w, War war, Realm loser) {
		Wars.end(w, war);
		for (int a : war.side(true)) {
			for (int d : war.side(false)) {
				if (w.alive(a) && w.alive(d)) {
					Wars.truce(w, a, d);
				}
			}
		}
		if (loser != null) {
			Realm winner = w.realm(loser.id == war.attacker ? war.defender : war.attacker);
			Changes.tokens(w, loser, WarTuning.LOST_WAR_TOKENS);
			Changes.tokens(w, winner, WarTuning.WON_WAR_TOKENS);
			loser.warsLost++;
			winner.warsWon++;
		}
		for (int ally : war.attackerAllies) {
			w.realm(war.attacker).addModifier(ally, ModKind.HELPED_IN_WAR);
		}
		for (int ally : war.defenderAllies) {
			w.realm(war.defender).addModifier(ally, ModKind.HELPED_IN_WAR);
		}
	}
}
