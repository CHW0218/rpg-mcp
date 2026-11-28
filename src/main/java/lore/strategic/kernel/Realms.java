package lore.strategic.kernel;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.War;
import lore.strategic.model.World;

/** Ownership changes, capitals and the removal of realms (spec 8.5). */
public final class Realms {
	private Realms() {
	}

	/** The provinces a realm owns, ascending id. */
	public static List<Province> owned(World w, int realm) {
		List<Province> out = new ArrayList<>();
		for (Province p : w.provinces) {
			if (p.owner == realm) {
				out.add(p);
			}
		}
		return out;
	}

	public static int totalProsperity(World w, int realm) {
		int sum = 0;
		for (Province p : w.provinces) {
			if (p.owner == realm) {
				sum += p.prosperity;
			}
		}
		return sum;
	}

	/** Gives a province to a new owner (or to none), who also controls it. Any siege of it ends. */
	public static void transfer(World w, Province p, int newOwner) {
		Realm old = w.realm(p.owner);
		p.owner = newOwner;
		p.controller = newOwner;
		p.siege = null;
		if (old != null) {
			fixCapital(w, old);
		}
		Realm r = w.realm(newOwner);
		if (r != null && r.kind.landed() && r.capital == World.NONE) {
			r.capital = p.id;
		}
	}

	/**
	 * A realm that lost its capital moves it to its highest-prosperity province (ties: lowest id).
	 */
	public static void fixCapital(World w, Realm r) {
		if (!r.alive || !r.kind.landed() || (r.capital != World.NONE && w.provinces[r.capital].owner == r.id)) {
			return;
		}
		Province best = null;
		for (Province p : w.provinces) {
			if (p.owner == r.id && (best == null || p.prosperity > best.prosperity)) {
				best = p;
			}
		}
		if (best != null) {
			r.capital = best.id;
		}
	}

	/**
	 * Removes a realm: its armies, its land (left unowned), its control, its treaties, wars and
	 * contracts.
	 */
	public static void remove(World w, Realm r) {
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

	/** Tick step 10: a KINGDOM or CITY that owns no province is destroyed. */
	public static void deaths(World w) {
		for (Realm r : w.landed()) {
			fixCapital(w, r);
			if (owned(w, r.id).isEmpty()) {
				fall(w, r);
			}
		}
	}

	private static void fall(World w, Realm r) {
		int years = (w.now() - r.foundedMonth) / WorldTuning.MONTHS_PER_YEAR;
		int event = w.log(new Event.RealmFell(w.now(), r.id, years));
		w.stats.landedDestroyed++;
		if (r.capital != World.NONE) {
			Site court = new Site(SiteKind.FALLEN_COURT, WorldTuning.FALLEN_COURT_TIER, w.now(), event);
			Effects.apply(w, new CreateSite(r.capital, court));
		}
		remove(w, r);
	}

	/**
	 * Tick step 10: a CITY that owns 4 or more provinces becomes a KINGDOM named for its capital.
	 */
	public static void crownCities(World w) {
		for (Realm r : w.living(RealmKind.CITY)) {
			if (owned(w, r.id).size() >= WorldTuning.CITY_CROWN_PROVINCES) {
				r.crown(Names.landed(RealmKind.KINGDOM, w.provinces[r.capital].name), w.now());
				r.ambition = Ambitions.choose(w, r);
				w.log(new Event.Crowned(w.now(), r.id));
			}
		}
	}
}
