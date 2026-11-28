package lore.strategic.gen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Grid;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Rounding;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Incomes;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Realms;

/** World generation steps 8 and 9 (spec 3): realms and their starting state. */
final class RealmSetup {
	private RealmSetup() {
	}

	static void found(World w) {
		for (int people = 0; people < WorldTuning.WILD_PEOPLE; people++) {
			placeRealms(w, people);
		}
		for (Realm r : w.landed()) {
			startingState(w, r);
		}
	}

	/** Step 8: splits a people's majority provinces among one to three realms. */
	private static void placeRealms(World w, int people) {
		List<Integer> land = new ArrayList<>();
		for (Province p : w.provinces) {
			if (p.majority() == people) {
				land.add(p.id);
			}
		}
		if (land.isEmpty()) {
			return;
		}
		int count = (int) Math.clamp(Math.round((double) land.size() / WorldTuning.PROVINCES_PER_REALM),
				WorldTuning.MIN_REALMS_PER_PEOPLE, WorldTuning.MAX_REALMS_PER_PEOPLE);
		int richest = land.get(0);
		for (int id : land) {
			if (w.provinces[id].prosperity > w.provinces[richest].prosperity) {
				richest = id;
			}
		}
		int[] capitals = Sampling.farthestPoints(land, count, richest);
		List<List<Integer>> shares = new ArrayList<>();
		for (int i = 0; i < capitals.length; i++) {
			shares.add(new ArrayList<>());
		}
		for (int id : land) {
			int nearest = 0;
			for (int i = 1; i < capitals.length; i++) {
				if (Grid.distance(id, capitals[i]) < Grid.distance(id, capitals[nearest])) {
					nearest = i;
				}
			}
			shares.get(nearest).add(id);
		}
		for (int i = 0; i < capitals.length; i++) {
			placeRealm(w, people, capitals[i], shares.get(i));
		}
	}

	/** A realm keeps the six provinces nearest its capital; a realm of one province is a CITY. */
	private static void placeRealm(World w, int people, int capital, List<Integer> share) {
		share.sort(Comparator.<Integer> comparingInt(id -> Grid.distance(id, capital)).thenComparingInt(id -> id));
		RealmKind kind = share.size() == WorldTuning.CITY_PROVINCES ? RealmKind.CITY : RealmKind.KINGDOM;
		Realm r = w.newRealm(kind, people);
		r.capital = capital;
		for (int i = 0; i < share.size(); i++) {
			Province p = w.provinces[share.get(i)];
			if (i < WorldTuning.MAX_REALM_PROVINCES) {
				p.owner = r.id;
				p.controller = r.id;
			} else {
				p.devastation = WorldTuning.LEFTOVER_DEVASTATION;
			}
		}
		if (kind == RealmKind.CITY) {
			Province p = w.provinces[capital];
			p.addProsperity(WorldTuning.CITY_PROSPERITY_BONUS);
			p.fort = WorldTuning.CITY_FORT;
		}
	}

	/** Step 9, with the house of stage 1 spec b.1 and b.4. */
	private static void startingState(World w, Realm r) {
		List<Province> land = Realms.owned(w, r.id);
		Province capital = w.provinces[r.capital];
		capital.fort = Math.max(capital.fort, WorldTuning.CAPITAL_FORT);
		for (Province p : land) {
			p.cores.add(r.id);
			if (p != capital && bordersAnotherRealm(w, p) && w.dice.chance(WorldTuning.BORDER_FORT_CHANCE)) {
				p.fort = WorldTuning.BORDER_FORT;
			}
		}
		int rulerAge = WorldTuning.RULER_BASE_AGE + w.dice.d(WorldTuning.RULER_AGE_DIE);
		Person ruler = Persons.ruler(w, r.people, rulerAge);
		Persons.foundHouse(w, ruler);
		r.house = ruler.house;
		Changes.ruler(w, r, ruler);
		if (w.dice.chance(WorldTuning.CHILD_CHANCE)) {
			Persons.kin(w, r, w.dice.d(WorldTuning.CHILD_AGE_DIE) - WorldTuning.CHILD_AGE_OFFSET, ruler.id);
		}
		if (w.dice.chance(WorldTuning.CADET_CHANCE)) {
			Persons.kin(w, r, WorldTuning.CADET_BASE_AGE + w.dice.d(WorldTuning.CADET_AGE_DIE), World.NONE);
		}
		r.legitimacy = WorldTuning.START_LEGITIMACY + w.dice.d(WorldTuning.START_LEGITIMACY_DIE);
		if (r.kind == RealmKind.KINGDOM) {
			r.generals.add(Persons.general(w, r.people).id);
		}
		r.stability = WorldTuning.START_STABILITY;
		Incomes.assess(w, r);
		r.treasury = WorldTuning.START_TREASURY_MONTHS * r.income;
		r.manpower = (int) (WorldTuning.START_MANPOWER_SHARE * r.maxManpower);
		double share = r.kind == RealmKind.CITY ? WorldTuning.CITY_STANDING_SHARE : WorldTuning.STANDING_SHARE;
		int size = Rounding.round250(share * r.maxManpower);
		if (size >= WorldTuning.MIN_ARMY) {
			Army army = w.addArmy(r.id, size, r.capital);
			army.leader = r.generals.isEmpty() ? World.NONE : r.generals.get(0);
		}
	}

	private static boolean bordersAnotherRealm(World w, Province p) {
		for (int n : p.neighbors) {
			int owner = w.provinces[n].owner;
			if (owner != World.NONE && owner != p.owner) {
				return true;
			}
		}
		return false;
	}
}
