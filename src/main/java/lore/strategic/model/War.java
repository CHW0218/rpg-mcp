package lore.strategic.model;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import lore.strategic.kernel.Components;

/** A war record (spec 2.6). The battle score is from the attacker's side. */
public final class War {
	public final int id;
	public final Components components = new Components();
	public final int attacker;
	public final int defender;
	public final TreeSet<Integer> attackerAllies = new TreeSet<>();
	public final TreeSet<Integer> defenderAllies = new TreeSet<>();
	public final Cause cause;
	/** Target provinces, ascending. */
	public final List<Integer> targets;
	public final int start;
	public int score;

	public War(int id, int attacker, int defender, Cause cause, List<Integer> targets, int start) {
		this.id = id;
		this.attacker = attacker;
		this.defender = defender;
		this.cause = cause;
		this.targets = List.copyOf(targets);
		this.start = start;
	}

	public boolean onAttackerSide(int realm) {
		return realm == attacker || attackerAllies.contains(realm);
	}

	public boolean onDefenderSide(int realm) {
		return realm == defender || defenderAllies.contains(realm);
	}

	public boolean involves(int realm) {
		return onAttackerSide(realm) || onDefenderSide(realm);
	}

	public boolean opposed(int a, int b) {
		return (onAttackerSide(a) && onDefenderSide(b)) || (onDefenderSide(a) && onAttackerSide(b));
	}

	public boolean sameSide(int a, int b) {
		return (onAttackerSide(a) && onAttackerSide(b)) || (onDefenderSide(a) && onDefenderSide(b));
	}

	/** One side's realms: the leader first, then its allies in ascending id. */
	public List<Integer> side(boolean attackerSide) {
		List<Integer> out = new ArrayList<>();
		out.add(attackerSide ? attacker : defender);
		out.addAll(attackerSide ? attackerAllies : defenderAllies);
		return out;
	}
}
