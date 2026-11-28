package lore.strategic.kernel;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.War;
import lore.strategic.model.World;

/** Who is hostile or friendly to whom, and who counts as at war (spec 2.6, 7.2, 8.1). */
public final class Relations {
	private Relations() {
	}

	/** The realm an army acts for: a company on a war contract acts as its employer (spec 9.3). */
	public static int acting(World w, Army a) {
		Realm r = w.realm(a.realm);
		if (r.company != null && r.company.state == CompanyState.WAR) {
			return r.company.employer;
		}
		return a.realm;
	}

	/** True if the realm is on either side of a War record. */
	public static boolean inWar(World w, int realm) {
		for (War war : w.wars) {
			if (war.involves(realm)) {
				return true;
			}
		}
		return false;
	}

	public static boolean opposedInWar(World w, int a, int b) {
		for (War war : w.wars) {
			if (war.opposed(a, b)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Hostility between two realms: opposite sides of a war; a horde against every realm that is
	 * not a horde; rebels against the owner of the province they rose in and that owner's allies.
	 */
	public static boolean hostile(World w, int a, int b) {
		if (a == b || !w.alive(a) || !w.alive(b)) {
			return false;
		}
		Realm ra = w.realm(a);
		Realm rb = w.realm(b);
		boolean hordeA = ra.kind == RealmKind.HORDE;
		boolean hordeB = rb.kind == RealmKind.HORDE;
		if (hordeA || hordeB) {
			return hordeA != hordeB;
		}
		if (ra.kind == RealmKind.REBELS) {
			return rebelsOppose(w, ra, b);
		}
		if (rb.kind == RealmKind.REBELS) {
			return rebelsOppose(w, rb, a);
		}
		return opposedInWar(w, a, b);
	}

	public static boolean hostile(World w, Army a, Army b) {
		return hostile(w, acting(w, a), acting(w, b));
	}

	public static boolean hostile(World w, Army a, int realm) {
		return hostile(w, acting(w, a), realm);
	}

	private static boolean rebelsOppose(World w, Realm rebels, int other) {
		int owner = w.provinces[rebels.rebellion.home].owner;
		if (!w.alive(owner)) {
			return false;
		}
		return other == owner || w.realm(owner).alliances.contains(other);
	}

	/** The same realm, an ally, or a realm on the same side of a war; never a hostile one. */
	public static boolean friendly(World w, int a, int b) {
		if (a == b) {
			return a != World.NONE;
		}
		if (!w.alive(a) || !w.alive(b) || hostile(w, a, b)) {
			return false;
		}
		if (w.realm(a).alliances.contains(b)) {
			return true;
		}
		for (War war : w.wars) {
			if (war.sameSide(a, b)) {
				return true;
			}
		}
		return false;
	}

	public static boolean hordeOrRebels(World w, int realm) {
		Realm r = w.realm(realm);
		return r != null && r.alive && (r.kind == RealmKind.HORDE || r.kind == RealmKind.REBELS);
	}

	/**
	 * The hostile horde and rebel realms on the realm's land, ascending id: each owns or controls
	 * one of the realm's provinces or stands in it with an army. With {@code coresToo}, provinces
	 * in the realm's cores count as well.
	 */
	public static List<Realm> intruders(World w, Realm r, boolean coresToo) {
		List<Realm> out = new ArrayList<>();
		for (Realm other : w.living()) {
			if (hordeOrRebels(w, other.id) && hostile(w, other.id, r.id) && intrudes(w, other.id, r.id, coresToo)) {
				out.add(other);
			}
		}
		return out;
	}

	private static boolean intrudes(World w, int intruder, int realm, boolean coresToo) {
		for (Province p : w.provinces) {
			if (p.owner != realm && !(coresToo && p.cores.contains(realm))) {
				continue;
			}
			if (p.owner == intruder || p.controller == intruder) {
				return true;
			}
			for (Army a : w.armiesAt(p.id)) {
				if (a.realm == intruder) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * "At war" for strategy: in a War, or against a horde or rebels on own or core land (spec 7.2
	 * act 1).
	 */
	public static boolean atWar(World w, Realm r) {
		return inWar(w, r.id) || !intruders(w, r, true).isEmpty();
	}

	/**
	 * True if the realm's armies take orders (spec 8.1, 16 item 13): it is in a War, hostile to
	 * living rebels, or faces a horde.
	 */
	public static boolean engaged(World w, Realm r) {
		if (inWar(w, r.id) || facesHorde(w, r)) {
			return true;
		}
		for (Realm other : w.living(RealmKind.REBELS)) {
			if (hostile(w, other.id, r.id)) {
				return true;
			}
		}
		return false;
	}

	/** True if some horde threatens the realm. */
	public static boolean facesHorde(World w, Realm r) {
		for (Realm horde : w.living(RealmKind.HORDE)) {
			if (threatens(w, horde.id, r)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A horde threatens a realm while it owns, controls, besieges or stands in a province the realm
	 * owns or has a core on, or a province adjacent to one the realm owns.
	 */
	public static boolean threatens(World w, int horde, Realm r) {
		for (Province p : w.provinces) {
			if (p.owner != r.id && !p.cores.contains(r.id) && !Borders.adjacentTo(w, r.id, p.id)) {
				continue;
			}
			if (p.owner == horde || p.controller == horde || (p.siege != null && p.siege.besieger == horde)) {
				return true;
			}
			for (Army a : w.armiesAt(p.id)) {
				if (a.realm == horde) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * True if the realm's armies may be ordered against another realm: it is hostile, and if it is
	 * a horde it threatens the realm. A horde's own armies go against anyone hostile.
	 */
	public static boolean ordersAgainst(World w, Realm r, int other) {
		if (!hostile(w, r.id, other)) {
			return false;
		}
		return r.kind == RealmKind.HORDE || w.realm(other).kind != RealmKind.HORDE || threatens(w, other, r);
	}
}
