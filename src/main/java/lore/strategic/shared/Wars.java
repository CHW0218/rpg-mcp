package lore.strategic.shared;

import lore.strategic.model.Army;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/** Treaties and the membership and ending of wars (spec 7.2 act 3, 8.4, 8.5). */
public final class Wars {
	private Wars() {
	}

	/** Adds a realm to one side of a war. An alliance with a realm on the other side ends. */
	public static void join(World w, War war, int realm, boolean attackerSide) {
		(attackerSide ? war.attackerAllies : war.defenderAllies).add(realm);
		for (int enemy : war.side(!attackerSide)) {
			endAlliance(w, realm, enemy);
		}
	}

	public static void ally(World w, int a, int b) {
		w.realm(a).alliances.add(b);
		w.realm(b).alliances.add(a);
	}

	public static void endAlliance(World w, int a, int b) {
		w.realm(a).alliances.remove(b);
		w.realm(b).alliances.remove(a);
	}

	public static boolean canAlly(Realm r) {
		return r.alliances.size() < WorldTuning.MAX_ALLIANCES;
	}

	/** A truce of 60 months between two realms. */
	public static void truce(World w, int a, int b) {
		truce(w, a, b, WorldTuning.TRUCE_MONTHS);
	}

	public static void truce(World w, int a, int b, int months) {
		int end = w.now() + months;
		w.realm(a).truces.put(b, end);
		w.realm(b).truces.put(a, end);
	}

	/**
	 * Ends a war with no terms: occupied provinces return to their owners' control, sieges between
	 * the sides end and company war contracts on both sides end.
	 */
	public static void end(World w, War war) {
		w.wars.remove(war);
		for (Province p : w.provinces) {
			if (p.occupied() && war.opposed(p.owner, p.controller) && !Relations.hostile(w, p.owner, p.controller)) {
				p.controller = p.owner;
			}
			if (p.siege != null && war.opposed(p.siege.besieger, p.controller)
					&& !Relations.hostile(w, p.siege.besieger, p.controller)) {
				p.siege = null;
			}
		}
		for (Realm c : w.living(RealmKind.COMPANY)) {
			if (c.company.state == CompanyState.WAR && war.involves(c.company.employer)) {
				release(w, c);
			}
		}
	}

	/** Ends a company's contract; it becomes IDLE where it stands (spec 9.3). */
	public static void release(World w, Realm company) {
		company.company.becomeIdle();
		for (Army a : w.armiesOf(company.id)) {
			a.clearOrders();
		}
	}
}
