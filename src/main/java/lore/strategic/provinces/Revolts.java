package lore.strategic.provinces;

import lore.strategic.kernel.AddCore;
import lore.strategic.kernel.Borders;
import lore.strategic.kernel.ChangeOwner;
import lore.strategic.kernel.Economy;
import lore.strategic.kernel.Effects;
import lore.strategic.kernel.EndRealm;
import lore.strategic.kernel.FoundRealm;
import lore.strategic.kernel.Names;
import lore.strategic.kernel.Persons;
import lore.strategic.kernel.RaiseArmy;
import lore.strategic.kernel.Wars;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/**
 * Rebels: rising, defecting, founding a realm or losing the land to the wild (spec 6.2, 16 item 8).
 */
public final class Revolts {
	private Revolts() {
	}

	/**
	 * A rising (spec 17.3): a REBELS realm appears in the province with one army of 300 x
	 * prosperity.
	 */
	public static Realm rise(World w, Province p, Realm owner) {
		int oppressed = largestOppressed(p, owner);
		Realm rebels = w.newRealm(RealmKind.REBELS, oppressed == World.NONE ? p.majority() : oppressed);
		rebels.rebellion.home = p.id;
		rebels.name = Names.rebels(p.name);
		Person leader = Persons.leader(w, rebels.people, w.dice.d(ProvincesTuning.REBEL_MIL_DIE));
		rebels.ruler = leader.id;
		Effects.apply(w,
				new RaiseArmy(rebels.id, ProvincesTuning.REBEL_SIZE_PER_PROSPERITY * p.prosperity, p.id, leader.id));
		owner.lastRevoltYear = w.year();
		w.stats.risings++;
		w.log(new Event.Revolt(w.now(), p.id, owner.id, oppressed));
		return rebels;
	}

	/**
	 * True while the rebels of a province are in the field; no new rising starts there meanwhile.
	 */
	public static boolean inTheField(World w, Province p) {
		for (Realm r : w.living(RealmKind.REBELS)) {
			if (r.rebellion.home == p.id) {
				return true;
			}
		}
		return false;
	}

	/** The oppressed people with the largest share in the province (ties: lowest id), or NONE. */
	private static int largestOppressed(Province p, Realm owner) {
		int best = World.NONE;
		for (int people = 0; people < WorldTuning.PEOPLES; people++) {
			if (owner.oppresses(people) && p.peoples[people] > 0
					&& (best == World.NONE || p.peoples[people] > p.peoples[best])) {
				best = people;
			}
		}
		return best;
	}

	/**
	 * Counts each rebel realm's months in control. After twelve the province defects to a kin
	 * neighbour; failing that, rebels of the wild people lose it to the wild and other rebels found
	 * a realm.
	 */
	public static void monthly(World w) {
		for (Realm rebels : w.living(RealmKind.REBELS)) {
			Province p = w.provinces[rebels.rebellion.home];
			Realm owner = w.realm(p.owner);
			if (owner == null || !owner.kind.landed()) {
				Effects.apply(w, new EndRealm(rebels.id));
				continue;
			}
			boolean inControl = p.controller == rebels.id;
			rebels.rebellion.monthsInControl = inControl ? rebels.rebellion.monthsInControl + 1 : 0;
			if (rebels.rebellion.monthsInControl < ProvincesTuning.REBEL_HOLD_MONTHS) {
				continue;
			}
			Realm kin = kinNeighbour(w, p, rebels);
			if (kin != null) {
				defect(w, p, rebels, kin);
			} else if (rebels.people == WorldTuning.WILD_PEOPLE) {
				loseToWild(w, p, rebels);
			} else {
				found(w, p, rebels, owner);
			}
		}
	}

	/**
	 * The lowest-id adjacent KINGDOM or CITY, other than the owner, whose primary people is the
	 * rebels'.
	 */
	private static Realm kinNeighbour(World w, Province p, Realm rebels) {
		for (Realm r : w.landed()) {
			if (r.id != p.owner && r.people == rebels.people && Borders.adjacentTo(w, r.id, p.id)) {
				return r;
			}
		}
		return null;
	}

	private static void defect(World w, Province p, Realm rebels, Realm kin) {
		Effects.apply(w, new EndRealm(rebels.id));
		Effects.apply(w, new ChangeOwner(p.id, kin.id));
		Effects.apply(w, new AddCore(p.id, kin.id));
		w.log(new Event.Defected(w.now(), p.id, kin.id));
	}

	/** The province becomes unowned with devastation of at least 40, and the rebels disband. */
	private static void loseToWild(World w, Province p, Realm rebels) {
		Effects.apply(w, new EndRealm(rebels.id));
		Effects.apply(w, new ChangeOwner(p.id, World.NONE));
		p.devastation = Math.max(p.devastation, ProvincesTuning.WILD_LOSS_DEVASTATION);
		w.log(new Event.LostToWild(w.now(), p.id));
	}

	/**
	 * A CITY if prosperity is at least 6, else a KINGDOM, with treasury 30, stability 1, manpower
	 * at half its maximum and a truce of 120 months with the former owner; the province's
	 * devastation falls to at most 40.
	 */
	private static void found(World w, Province p, Realm rebels, Realm oldOwner) {
		RealmKind kind = p.prosperity >= ProvincesTuning.REBEL_CITY_PROSPERITY ? RealmKind.CITY : RealmKind.KINGDOM;
		Effects.apply(w, new FoundRealm(kind, p.id, rebels.id, ProvincesTuning.REBEL_REALM_STABILITY,
				ProvincesTuning.REBEL_REALM_TREASURY));
		Realm r = w.realms.getLast();
		p.devastation = Math.min(p.devastation, ProvincesTuning.REBEL_REALM_MAX_DEVASTATION);
		Economy.assess(w, r);
		r.manpower = (int) (ProvincesTuning.REBEL_REALM_MANPOWER_SHARE * r.maxManpower);
		Wars.truce(w, oldOwner.id, r.id, ProvincesTuning.REBEL_TRUCE_MONTHS);
		w.log(new Event.RealmFounded(w.now(), p.id, r.id, r.ruler, World.NONE));
	}
}
