package lore.strategic.shared;

import java.util.ArrayList;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/** The changes to state that other modules read to make decisions (spec a.4). */
public final class Changes {
	private Changes() {
	}

	/** Gives a province to a new owner (or to none), who also controls it. Any siege of it ends. */
	public static void owner(World w, Province p, int realm) {
		Realm old = w.realm(p.owner);
		p.owner = realm;
		p.ownerSince = w.now();
		p.controller = realm;
		p.siege = null;
		if (old != null) {
			Realms.fixCapital(w, old);
		}
		Realm r = w.realm(realm);
		if (r != null && r.kind.landed() && r.capital == World.NONE) {
			r.capital = p.id;
		}
	}

	/** Seats a ruler and sets the regency flag from the ruler's age. */
	public static void ruler(World w, Realm r, Person ruler) {
		r.ruler = ruler.id;
		r.regency = ruler.age(w.now()) < WorldTuning.ADULT_AGE;
		w.stats.rulers++;
		w.stats.rulersOf[ruler.people]++;
		ruler.temper.forEach(t -> w.stats.rulerTraits[ruler.people][t.ordinal()]++);
	}

	/**
	 * The death, in battle or of age, of a general or of a horde, company or rebel leader (spec
	 * 8.2, 11.1).
	 */
	public static void kill(World w, Realm r, Person p) {
		p.alive = false;
		Armies.unlead(w, p.id);
		switch (r.kind) {
		case KINGDOM, CITY -> r.generals.remove((Integer) p.id);
		case HORDE -> {
			replace(w, r);
			if (w.dice.chance(WorldTuning.HORDE_SPLIT_CHANCE)) {
				for (Army a : w.armiesOf(r.id)) {
					Armies.resize(w, a, a.size / WorldTuning.HALF);
				}
			}
		}
		case COMPANY -> replace(w, r);
		case REBELS -> r.ruler = World.NONE;
		}
	}

	/** A new leader (mil d4 + 1) takes over the realm and its armies. */
	private static void replace(World w, Realm r) {
		int mil = w.dice.d(WorldTuning.NEW_LEADER_MIL_DIE) + WorldTuning.NEW_LEADER_MIL_BONUS;
		Person leader = Persons.leader(w, r.people, mil);
		r.ruler = leader.id;
		for (Army a : w.armiesOf(r.id)) {
			a.leader = leader.id;
		}
	}

	/**
	 * Replaces a rebel realm (spec 6.2) or company (spec 9.2) by a new KINGDOM or CITY on the
	 * province: its leader becomes ruler, its army the realm's army, its people the realm's primary
	 * people. With no founders (a free town, stage 1 spec c.4) the people is the province's
	 * majority and the ruler a new person. The realm starts at step 4 with a core on the province
	 * and no manpower.
	 */
	public static Realm foundRealm(World w, RealmKind kind, Province p, Realm founders, int treasury) {
		Realm r = w.newRealm(kind, founders == null ? p.majority() : founders.people);
		r.name = Names.landed(kind, p.name);
		r.step = WorldTuning.NEW_REALM_STEP;
		r.treasury = treasury;
		Person leader = null;
		if (founders != null) {
			for (Army a : w.armiesOf(founders.id)) {
				a.realm = r.id;
				a.leader = World.NONE;
				a.clearOrders();
			}
			leader = w.person(founders.ruler);
			endRealm(w, founders);
		}
		owner(w, p, r.id);
		r.capital = p.id;
		p.cores.add(r.id);
		if (leader != null && leader.alive) {
			Persons.crown(w, r, leader);
		} else {
			int age = WorldTuning.NEW_RULER_BASE_AGE + w.dice.d(WorldTuning.NEW_RULER_AGE_DIE);
			ruler(w, r, Persons.ruler(w, r.people, age));
		}
		r.ambition = Ambitions.choose(w, r);
		w.stats.landedFounded++;
		return r;
	}

	/**
	 * Removes a realm: its armies, its land (left unowned), its control, its treaties, wars and
	 * contracts.
	 */
	public static void endRealm(World w, Realm r) {
		if (!r.alive) {
			return;
		}
		w.retire(r);
		if (r.rebellion != null) {
			// A rising has ended: unrest falls to 0 and the aftermath begins (spec 17.3).
			Province home = w.provinces[r.rebellion.home];
			home.unrest = 0;
			home.aftermath = WorldTuning.AFTERMATH;
		}
		for (Army a : w.armiesOf(r.id)) {
			w.removeArmy(a);
		}
		for (War war : new ArrayList<>(w.wars)) {
			if (war.attacker == r.id || war.defender == r.id) {
				Wars.end(w, war);
			} else {
				war.attackerAllies.remove(r.id);
				war.defenderAllies.remove(r.id);
			}
		}
		for (Province p : w.provinces) {
			if (p.owner == r.id) {
				p.owner = World.NONE;
				p.controller = World.NONE;
				p.siege = null;
			} else if (p.controller == r.id) {
				p.controller = p.owner;
			}
			if (p.siege != null && p.siege.besieger == r.id) {
				p.siege = null;
			}
		}
		for (int ally : new ArrayList<>(r.alliances)) {
			Wars.endAlliance(w, r.id, ally);
		}
		for (Realm other : w.living()) {
			if (other.overlord == r.id) {
				other.overlord = World.NONE;
			}
			if (other.company != null && other.company.employer == r.id) {
				Wars.release(w, other);
			}
			if (other.company != null && other.company.sponsor == r.id) {
				other.company.sponsor = World.NONE;
			}
		}
	}

	/** Adds tokens to a realm and logs a change of step (stage 1 spec c.2, c.5). */
	public static void tokens(World w, Realm r, int n) {
		int change = r.addTokens(n);
		if (change != 0) {
			w.log(change > 0 ? new Event.Rose(w.now(), r.id) : new Event.Waned(w.now(), r.id));
		}
	}

	/** A realm raises an army in a province under a leader, or under none. */
	public static Army raiseArmy(World w, int realm, int size, int province, int leader) {
		Army a = w.addArmy(realm, size, province);
		a.leader = leader;
		return a;
	}

	/** Removes an army. A company, and a horde or rebel realm left with no army, goes with it. */
	public static void removeArmy(World w, Army a) {
		w.removeArmy(a);
		Realm r = w.realm(a.realm);
		if (!r.alive || !w.armiesOf(r.id).isEmpty()) {
			return;
		}
		switch (r.kind) {
		case COMPANY -> w.log(new Event.CompanyLost(w.now(), r.id, a.province));
		case HORDE -> w.log(new Event.HordeBroken(w.now(), r.id));
		case REBELS -> {
			int home = r.rebellion.home;
			if (w.alive(w.provinces[home].owner)) {
				w.log(new Event.RevoltCrushed(w.now(), w.provinces[home].owner, home));
			}
		}
		case KINGDOM, CITY -> {
			return;
		}
		}
		endRealm(w, r);
	}

	/**
	 * Unrest from an event or a sack. Only land held by a kingdom or city carries unrest (spec
	 * 17.3).
	 */
	public static void unrest(World w, Province p, double amount) {
		Realm owner = w.realm(p.owner);
		if (owner != null && owner.kind.landed()) {
			p.unrest = Math.clamp(p.unrest + amount, 0, WorldTuning.UNREST_MAX);
		}
	}
}
