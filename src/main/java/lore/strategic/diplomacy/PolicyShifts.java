package lore.strategic.diplomacy;

import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Policy;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Yearly changes of policy toward peoples (spec 11.3). */
public final class PolicyShifts {
	private PolicyShifts() {
	}

	static void yearly(World w) {
		for (Realm r : w.landed()) {
			Person ruler = w.person(r.ruler);
			double[] shares = shares(w, r);
			if (ruler.zealot) {
				oppress(w, r, shares);
			} else if (ruler.adm >= DiplomacyTuning.RELENT_MIN_ADM
					&& w.year() - r.lastRevoltYear <= DiplomacyTuning.RELENT_YEARS) {
				relent(w, r);
			}
			if (ruler.adm >= DiplomacyTuning.ACCEPT_MIN_ADM) {
				accept(w, r, shares);
			}
		}
	}

	/** Each people's share of the realm, weighted by prosperity. */
	public static double[] shares(World w, Realm r) {
		double[] shares = new double[WorldTuning.PEOPLES];
		double total = 0;
		for (Province p : w.provinces) {
			if (p.owner == r.id) {
				total += p.prosperity * (double) WorldTuning.SHARE_TOTAL;
				for (int people = 0; people < WorldTuning.PEOPLES; people++) {
					shares[people] += p.prosperity * p.peoples[people];
				}
			}
		}
		for (int people = 0; people < WorldTuning.PEOPLES && total > 0; people++) {
			shares[people] /= total;
		}
		return shares;
	}

	/**
	 * A zealot: the TOLERATED people (not the wild one) with the largest share, if at least 5%, is
	 * OPPRESSED.
	 */
	private static void oppress(World w, Realm r, double[] shares) {
		int largest = World.NONE;
		for (int people = 0; people < WorldTuning.WILD_PEOPLE; people++) {
			if (r.policy[people] == Policy.TOLERATED && (largest == World.NONE || shares[people] > shares[largest])) {
				largest = people;
			}
		}
		if (largest != World.NONE && shares[largest] >= DiplomacyTuning.OPPRESS_MIN_SHARE
				&& w.dice.chance(DiplomacyTuning.OPPRESS_CHANCE)) {
			change(w, r, largest, Policy.OPPRESSED, Event.Turn.OPPRESSED);
		}
	}

	/**
	 * After a revolt in the last 10 years: the lowest-id OPPRESSED people other than the wild one
	 * is TOLERATED.
	 */
	private static void relent(World w, Realm r) {
		for (int people = 0; people < WorldTuning.WILD_PEOPLE; people++) {
			if (r.policy[people] == Policy.OPPRESSED) {
				if (w.dice.chance(DiplomacyTuning.RELENT_CHANCE)) {
					change(w, r, people, Policy.TOLERATED, Event.Turn.RELENTED);
				}
				return;
			}
		}
	}

	/** The lowest-id TOLERATED people holding at least 25% of the realm is ACCEPTED. */
	private static void accept(World w, Realm r, double[] shares) {
		for (int people = 0; people < WorldTuning.PEOPLES; people++) {
			if (r.policy[people] == Policy.TOLERATED && shares[people] >= DiplomacyTuning.ACCEPT_MIN_SHARE) {
				if (w.dice.chance(DiplomacyTuning.ACCEPT_CHANCE)) {
					change(w, r, people, Policy.ACCEPTED, Event.Turn.ACCEPTED);
				}
				return;
			}
		}
	}

	private static void change(World w, Realm r, int people, Policy policy, Event.Turn turn) {
		r.policy[people] = policy;
		w.log(new Event.PolicyChanged(w.now(), r.id, people, turn));
	}
}
