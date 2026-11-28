package lore.strategic.people;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Borders;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Reach;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Relations;

/** Cohesion by rank: the yearly ranking, the edge and falling apart (stage 1 spec c.2, c.4). */
public final class Cohesion {
	private Cohesion() {
	}

	/** The peak and counted age; the ranking; then for each realm falling apart or the edge. */
	public static void yearly(World w) {
		List<Realm> realms = w.landed();
		for (Realm r : realms) {
			r.pastPeak |= r.step == WorldTuning.STEP_MAX || Realms.owned(w, r.id).size() >= PeopleTuning.PEAK_PROVINCES;
			r.countedAge += r.pastPeak ? 1 : 0;
		}
		rank(w, realms);
		for (Realm r : realms) {
			if (r.step == WorldTuning.STEP_MIN && r.tokens <= -WorldTuning.STEP_TOKENS) {
				fallApart(w, r);
			} else {
				edge(w, r);
			}
		}
	}

	/**
	 * Highest ratio first (ties: lowest id); with n >= 3 and k = ceil(n / 3) the first k gain a
	 * token and the last k lose one, each with chance 0.35, dice in rank order.
	 */
	private static void rank(World w, List<Realm> realms) {
		int n = realms.size();
		if (n < PeopleTuning.RANK_MIN_REALMS) {
			return;
		}
		double[] ratio = new double[w.realms.size()];
		for (Realm r : realms) {
			ratio[r.id] = vigour(w, r);
		}
		List<Realm> order = new ArrayList<>(realms);
		order.sort(Comparator.comparingDouble((Realm r) -> -ratio[r.id]).thenComparingInt(r -> r.id));
		int k = Math.ceilDiv(n, PeopleTuning.RANK_PARTS);
		for (int i = 0; i < n; i++) {
			int token = i < k ? PeopleTuning.RANK_TOKEN : i >= n - k ? -PeopleTuning.RANK_TOKEN : 0;
			if (token != 0 && w.dice.chance(PeopleTuning.TOKEN_CHANCE)) {
				Changes.tokens(w, order.get(i), token);
			}
		}
	}

	/**
	 * Strength less burden (design C section 7). Size is no part of it: reach already charges for
	 * size.
	 */
	public static double vigour(World w, Realm r) {
		List<Province> owned = Realms.owned(w, r.id);
		int exposed = 0;
		int gained = 0;
		for (Province p : owned) {
			exposed += exposed(w, r, p) ? 1 : 0;
			gained += w.now() - p.ownerSince < PeopleTuning.GAINED_MONTHS ? 1 : 0;
		}
		double strength = r.legitimacy / PeopleTuning.STRENGTH_LEGITIMACY_DIVISOR
				+ (threatened(w, r) ? PeopleTuning.STRENGTH_THREAT : 0)
				+ PeopleTuning.STRENGTH_BORDER * exposed / owned.size();
		double burden = PeopleTuning.BURDEN_PER_GAIN * gained / owned.size()
				+ r.countedAge / PeopleTuning.BURDEN_AGE_DIVISOR;
		return strength - burden;
	}

	/** Borders another people's realm, a horde's land, or unowned land. */
	private static boolean exposed(World w, Realm r, Province p) {
		for (int n : p.neighbors) {
			Realm other = w.realm(w.provinces[n].owner);
			if (other == null || other.kind == RealmKind.HORDE || other.people != r.people) {
				return true;
			}
		}
		return false;
	}

	/** In a war, with a hostile army on a province the realm owns or has a core on. */
	private static boolean threatened(World w, Realm r) {
		if (!Relations.inWar(w, r.id)) {
			return false;
		}
		for (Province p : w.provinces) {
			if ((p.owner == r.id || p.cores.contains(r.id))
					&& w.armiesAt(p.id).stream().anyMatch(a -> Relations.hostile(w, a, r.id))) {
				return true;
			}
		}
		return false;
	}

	/** At steps 2 and 1, not in crisis: with the step's chance the farthest far province leaves. */
	private static void edge(World w, Realm r) {
		double chance = PeopleTuning.EDGE_CHANCE[r.step];
		if (chance == 0 || Pretenders.inCrisis(w, r)) {
			return;
		}
		List<Province> far = far(w, r);
		if (!far.isEmpty() && w.dice.chance(chance)) {
			w.stats.edgeLosses++;
			leave(w, r, far.get(0));
		}
	}

	/** Every far province leaves; the realm returns to step 3 and is in crisis for 240 months. */
	private static void fallApart(World w, Realm r) {
		List<Province> far = far(w, r);
		if (far.isEmpty()) {
			return;
		}
		w.stats.fallingsApart++;
		w.log(new Event.FellApart(w.now(), r.id, far.size()));
		for (Province p : far) {
			leave(w, r, p);
		}
		r.step = WorldTuning.MIDDLE_STEP;
		r.tokens = 0;
		r.countedAge /= WorldTuning.HALF;
		r.crisisUntil = w.now() + PeopleTuning.FALL_CRISIS_MONTHS;
	}

	/** The owned provinces at distance 2 or more, farthest first (ties: lowest id). */
	private static List<Province> far(World w, Realm r) {
		int[] dist = Reach.distances(w, r);
		List<Province> out = Realms.owned(w, r.id);
		out.removeIf(p -> dist[p.id] < PeopleTuning.EDGE_DISTANCE);
		out.sort(Comparator.comparingInt((Province p) -> -dist[p.id]).thenComparingInt(p -> p.id));
		return out;
	}

	/**
	 * The province goes over to the lowest-id KINGDOM or CITY next to it whose people is its
	 * majority and that is not at war with the realm; else it stands alone as a free town, a CITY.
	 */
	public static void leave(World w, Realm r, Province p) {
		Realm to = w.landed().stream().filter(k -> k != r && k.people == p.majority()
				&& Borders.adjacentTo(w, k.id, p.id) && !Relations.opposedInWar(w, k.id, r.id)).findFirst()
				.orElse(null);
		boolean freeTown = to == null;
		if (freeTown) {
			to = Changes.foundRealm(w, RealmKind.CITY, p, null, PeopleTuning.FREE_TOWN_TREASURY);
			Succession.founded(w, to);
		} else {
			Changes.owner(w, p, to.id);
			p.cores.add(to.id);
		}
		w.log(new Event.EdgeLeft(w.now(), p.id, r.id, to.id, freeTown));
	}
}
