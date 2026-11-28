package lore.strategic.shared;

import lore.strategic.model.ModKind;
import lore.strategic.model.OpinionMod;
import lore.strategic.model.Policy;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/**
 * Opinions between realms (spec 7.1). An opinion is computed from the current state whenever it is
 * asked for, so it is never stale.
 */
public final class Opinions {
	private Opinions() {
	}

	/** Realm a's opinion of realm b. */
	public static double of(World w, int a, int b) {
		Realm ra = w.realm(a);
		Realm rb = w.realm(b);
		if (ra == null || rb == null || a == b) {
			return 0;
		}
		double v = 0;
		if (ra.people == rb.people) {
			v += WorldTuning.OPINION_SAME_PEOPLE;
		}
		Policy toward = rb.policy[ra.people];
		if (toward == Policy.OPPRESSED) {
			v += WorldTuning.OPINION_OPPRESSED;
		} else if (toward == Policy.ACCEPTED && ra.people != rb.people) {
			v += WorldTuning.OPINION_ACCEPTED;
		}
		v += Math.max(WorldTuning.OPINION_CORE_FLOOR, WorldTuning.OPINION_PER_CORE * coresHeld(w, a, b));
		if (ra.alliances.contains(b)) {
			v += WorldTuning.OPINION_ALLIED;
		}
		if (Relations.opposedInWar(w, a, b)) {
			v += WorldTuning.OPINION_WAR;
		}
		// Design stage 9, 5.2: the negative modifiers a wrathful ruler holds count x 1.5, a patient one's x 0.7.
		double grudge = WorldTuning.GRUDGE_TEMPER[Persons.side(w, ra, Trait.WRATHFUL)];
		double aggression = 0;
		for (OpinionMod m : ra.modifiers) {
			double value = m.value < 0 ? grudge * m.value : m.value;
			if (m.other == b && m.kind == ModKind.AGGRESSION) {
				aggression += value;
			} else if (m.other == b) {
				v += value;
			}
		}
		return v + Math.max(WorldTuning.AGGRESSION_FLOOR, aggression) + fear(w, a, b);
	}

	/**
	 * Fear of size (spec 17.8): for a within 3 steps of b's border, -60 x max(0, share(b) - 0.15) /
	 * 0.15, to at most -60, where share is b's part of all owned provinces.
	 */
	private static double fear(World w, int a, int b) {
		int owned = 0;
		int held = 0;
		for (Province p : w.provinces) {
			owned += p.owner != World.NONE ? 1 : 0;
			held += p.owner == b ? 1 : 0;
		}
		double excess = owned == 0 ? 0 : (double) held / owned - WorldTuning.FEAR_SHARE;
		if (excess <= 0 || !Borders.within(w, b, a, WorldTuning.FEAR_RANGE)) {
			return 0;
		}
		return Math.max(WorldTuning.OPINION_FEAR, WorldTuning.OPINION_FEAR * excess / WorldTuning.FEAR_SHARE);
	}

	/** Provinces in a's cores that b owns. */
	private static int coresHeld(World w, int a, int b) {
		int n = 0;
		for (Province p : w.provinces) {
			if (p.owner == b && p.cores.contains(a)) {
				n++;
			}
		}
		return n;
	}
}
