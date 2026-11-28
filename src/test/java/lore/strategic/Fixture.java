package lore.strategic;

import java.util.Arrays;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Cause;
import lore.strategic.model.House;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.War;
import lore.strategic.model.Ways;
import lore.strategic.model.World;
import lore.strategic.shared.Changes;

/**
 * A hand-built world for rule tests: 48 unowned plains provinces of prosperity 5 peopled by people
 * 0, scripted dice, peoples whose ways tilt no temper, and the clock at month 0.
 */
final class Fixture {
	static final int PROSPERITY = 5;
	/** A month of summer, where no rule of the seasons applies. */
	static final int SUMMER = 6;
	final ScriptedDice dice = new ScriptedDice();
	final World w = new World(0, dice, World.NONE);
	/** A running maximum a test may keep. */
	double worst;

	Fixture() {
		w.month = 0;
		Arrays.fill(w.ways, new Ways(List.of(), List.of()));
		for (Province p : w.provinces) {
			p.name = "P" + p.id;
			p.prosperity = PROSPERITY;
			p.peoples[0] = 100;
		}
	}

	Province province(int id) {
		return w.provinces[id];
	}

	/**
	 * A KINGDOM of the given people owning the provinces, with cores; the first is its capital. Its
	 * ruler, aged 30, founds a house of the people.
	 */
	Realm kingdom(int people, int ... provinces) {
		return realm(RealmKind.KINGDOM, people, provinces);
	}

	/** A CITY of the given people owning the provinces, with cores; the first is its capital. */
	Realm city(int people, int ... provinces) {
		return realm(RealmKind.CITY, people, provinces);
	}

	private Realm realm(RealmKind kind, int people, int ... provinces) {
		Realm r = w.newRealm(kind, people);
		r.name = (kind == RealmKind.CITY ? "City " : "Kingdom ") + r.id;
		r.capital = provinces[0];
		for (int id : provinces) {
			Province p = w.provinces[id];
			p.owner = r.id;
			p.controller = r.id;
			p.cores.add(r.id);
		}
		Person ruler = person(people, 30);
		w.houses.add(new House(w.houses.size(), "House " + r.id, people, 0));
		r.house = w.houses.size() - 1;
		ruler.house = r.house;
		Changes.ruler(w, r, ruler);
		return r;
	}

	/** A person with all stats 0. */
	Person person(int people, int age) {
		Person p = w.newPerson(people, age);
		p.name = "Person " + p.id;
		return p;
	}

	Army army(Realm r, int size, int province) {
		return w.addArmy(r.id, size, province);
	}

	War war(Realm attacker, Realm defender, Integer ... targets) {
		return w.newWar(attacker.id, defender.id, Cause.CLAIM, List.of(targets));
	}

	/** An enemy's occupation of a province. */
	void occupy(int province, Realm controller) {
		w.provinces[province].controller = controller.id;
	}
}
