package lore.strategic.war;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import lore.strategic.model.Ambition;
import lore.strategic.model.Cause;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.shared.Ambitions;
import lore.strategic.shared.Borders;
import lore.strategic.shared.Opinions;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Strength;

/** Who a realm may declare war on, and why (spec 7.2 act 3 as revised by 16 item 12 and 17.7). */
final class CasusBelli {
	private CasusBelli() {
	}

	/**
	 * Every valid (target, cause) pair, by target id and then in the spec's order of causes. A
	 * target is valid when this side's strength is at least the target side's, x 0.85 under a bold
	 * ruler and x 1.2 under a cautious one (design stage 9, 5.2).
	 */
	static List<WarTarget> options(World w, Realm r) {
		List<WarTarget> out = new ArrayList<>();
		double mine = Strength.withAllies(w, r.id);
		double needed = WarTuning.WAR_STRENGTH_RATIO * WarTuning.WAR_RATIO_TEMPER[Persons.side(w, r, Trait.BOLD)];
		for (Realm t : w.landed()) {
			if (!eligible(w, r, t)) {
				continue;
			}
			double theirs = Strength.withAllies(w, t.id);
			double ratio = theirs > 0 ? mine / theirs : Double.POSITIVE_INFINITY;
			if (ratio >= needed) {
				addCauses(w, r, t, ratio, out);
			}
		}
		return out;
	}

	/** Alive, not this realm, not an ally, not its overlord or tributary, not under truce. */
	private static boolean eligible(World w, Realm r, Realm t) {
		return t.id != r.id && !r.alliances.contains(t.id) && r.overlord != t.id && t.overlord != r.id
				&& !r.underTruce(t.id, w.month);
	}

	/**
	 * Adds one pair for each cause this realm has against the target. A CITY has only RECONQUEST.
	 */
	private static void addCauses(World w, Realm r, Realm t, double ratio, List<WarTarget> out) {
		add(out, t, Cause.RECONQUEST, provinces(w, t, p -> p.cores.contains(r.id)), ratio);
		if (r.kind == RealmKind.CITY) {
			return;
		}
		if (r.ambition == Ambition.UNITE) {
			add(out, t, Cause.UNIFY, provinces(w, t, p -> Ambitions.kinAbroad(w, r, p)), ratio);
		}
		add(out, t, Cause.CLAIM, provinces(w, t, p -> r.claims.containsKey(p.id)), ratio);
		if (t.oppresses(r.people)) {
			add(out, t, Cause.LIBERATE,
					provinces(w, t, p -> p.majority() == r.people && Borders.adjacentTo(w, r.id, p.id)), ratio);
		}
		if (r.ambition == Ambition.EXPAND
				&& Borders.adjacent(w, r.id, t.id) && WarTuning.SUBJUGATE_PROSPERITY_RATIO
						* Realms.totalProsperity(w, t.id) <= Realms.totalProsperity(w, r.id)
				&& Opinions.of(w, r.id, t.id) < WarTuning.SUBJUGATE_MAX_OPINION) {
			out.add(new WarTarget(t.id, Cause.SUBJUGATE, List.of(), ratio));
		}
		if (r.throneClaims.containsKey(t.id)) {
			out.add(new WarTarget(t.id, Cause.THRONE, List.of(), ratio));
		}
	}

	/** A cause that rests on provinces holds only if there are some. */
	private static void add(List<WarTarget> out, Realm t, Cause cause, List<Integer> provinces, double ratio) {
		if (!provinces.isEmpty()) {
			out.add(new WarTarget(t.id, cause, provinces, ratio));
		}
	}

	/** The target's provinces that pass the test, ascending id. */
	private static List<Integer> provinces(World w, Realm t, Predicate<Province> test) {
		List<Integer> out = new ArrayList<>();
		for (Province p : w.provinces) {
			if (p.owner == t.id && test.test(p)) {
				out.add(p.id);
			}
		}
		return out;
	}
}
