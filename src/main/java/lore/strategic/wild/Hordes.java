package lore.strategic.wild;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Rounding;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Armies;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Names;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Realms;

/**
 * Hordes: how they appear and grow (spec 7.3, 11.7, 11.9), and the year's incursion (spec 17.12).
 * They take no strategic acts.
 */
public final class Hordes {
	private Hordes() {
	}

	/**
	 * Each army gains 2% a month while the horde owns a province, up to 1.5 x its starting size.
	 */
	static void grow(World w, Realm horde) {
		if (Realms.owned(w, horde.id).isEmpty()) {
			for (Army a : w.armiesOf(horde.id)) {
				Armies.lose(w, a, Rounding.loss(a.size, WildTuning.HORDE_ATTRITION));
			}
			return;
		}
		for (Army a : w.armiesOf(horde.id)) {
			int limit = (int) (WildTuning.HORDE_MAX_GROWTH * a.startSize);
			int grown = a.size + (int) Math.round(a.size * WildTuning.HORDE_GROWTH);
			a.size = Math.max(a.size, Math.min(grown, limit));
		}
	}

	/**
	 * A horde of the wild people appears in a province with one army; it owns the province if
	 * nobody does.
	 */
	public static Realm appear(World w, Province p, int size, int mil) {
		Realm horde = w.newRealm(RealmKind.HORDE, WorldTuning.WILD_PEOPLE);
		Person leader = Persons.leader(w, horde.people, mil);
		horde.ruler = leader.id;
		horde.name = Names.horde(leader.name);
		Changes.raiseArmy(w, horde.id, size, p.id, leader.id);
		if (p.owner == World.NONE) {
			Changes.owner(w, p, horde.id);
		}
		return horde;
	}

	/**
	 * A horde that has owned a province outside the deep wild for 120 months becomes a KINGDOM
	 * there (the lowest id if several); its other provinces pass to the new realm with a core.
	 */
	public static void settle(World w) {
		for (Realm horde : w.living(RealmKind.HORDE)) {
			List<Province> held = Realms.owned(w, horde.id);
			Province seat = held.stream()
					.filter(p -> !p.wild() && w.now() - p.ownerSince >= WildTuning.HORDE_SETTLE_MONTHS).findFirst()
					.orElse(null);
			if (seat == null) {
				continue;
			}
			Realm realm = Changes.foundRealm(w, RealmKind.KINGDOM, seat, horde, horde.treasury);
			for (Province p : held) {
				if (p != seat) {
					Changes.owner(w, p, realm.id);
					p.cores.add(realm.id);
				}
			}
			w.log(new Event.HordeSettled(w.now(), horde.id, seat.id, realm.id));
		}
	}

	/**
	 * With fewer than 2 hordes, one incursion a year with chance min(0.1, 0.01 x n / 4), where n is
	 * the number of lairs plus the number of unowned provinces with devastation of at least 35, at
	 * one such province.
	 */
	static void incursion(World w) {
		List<Province> wilds = new ArrayList<>();
		int n = 0;
		for (Province p : w.provinces) {
			boolean waste = p.owner == World.NONE && p.devastation >= WildTuning.INCURSION_DEVASTATION;
			n += (p.lair() != null ? 1 : 0) + (waste ? 1 : 0);
			if (p.lair() != null || waste) {
				wilds.add(p);
			}
		}
		double chance = Math.min(WildTuning.INCURSION_MAX_CHANCE,
				WildTuning.INCURSION_CHANCE * n / WildTuning.INCURSION_DIVISOR);
		if (wilds.isEmpty() || w.living(RealmKind.HORDE).size() >= WildTuning.MAX_HORDES || !w.dice.chance(chance)) {
			return;
		}
		Province p = w.dice.pick(wilds);
		int size = WildTuning.HORDE_BASE_SIZE + WildTuning.HORDE_SIZE_STEP * w.dice.d(WildTuning.HORDE_SIZE_DIE);
		int mil = w.dice.d(WildTuning.HORDE_MIL_DIE) + WildTuning.HORDE_MIL_BONUS;
		Realm horde = appear(w, p, size, mil);
		w.log(new Event.Incursion(w.now(), horde.id, p.id));
	}
}
