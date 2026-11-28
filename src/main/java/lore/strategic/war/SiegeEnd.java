package lore.strategic.war;

import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.World;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Relations;

/** What happens when a siege completes (spec 8.3, 16 item 14, 17.2). */
final class SiegeEnd {
	private SiegeEnd() {
	}

	static void fall(World w, Province p, Realm besieger, int months) {
		Realm owner = w.realm(p.owner);
		boolean capital = owner != null && owner.capital == p.id;
		boolean retakenCore = p.cores.contains(besieger.id);
		p.siege = null;
		if (besieger.kind == RealmKind.HORDE) {
			hordeSacks(w, p, besieger, months, capital);
			return;
		}
		if (owner != null && owner.kind == RealmKind.HORDE && p.wild()) {
			Changes.owner(w, p, World.NONE); // design D rule 5: retaken wild land stays wild
		} else if (owner != null && owner.kind == RealmKind.HORDE) {
			Realm heir = heirToHordeLand(w, p, besieger);
			Changes.owner(w, p, heir.id);
			p.cores.add(heir.id);
		} else if (owner != null && !Relations.hostile(w, besieger.id, owner.id)) {
			// The owner itself, or a realm that is not its enemy, has driven out the occupier.
			p.controller = owner.id;
		} else {
			p.controller = besieger.id;
		}
		if (!retakenCore) {
			p.damage(WarTuning.SACK);
			Changes.unrest(w, p, WarTuning.SACK_UNREST);
		}
		int event = w.log(new Event.SiegeWon(w.now(), p.id, besieger.id, months, false, capital));
		if (!retakenCore) {
			leaveRuin(w, p, event);
		}
	}

	/**
	 * A horde's sack: devastation += 50 x (1 - devastation/100), prosperity -1 if devastation was
	 * below 50, and the horde owns the province.
	 */
	private static void hordeSacks(World w, Province p, Realm horde, int months, boolean capital) {
		boolean prosperous = p.devastation < WarTuning.SACK_PROSPERITY_DEVASTATION;
		p.damage(WarTuning.HORDE_SACK);
		if (prosperous) {
			p.addProsperity(-WarTuning.SACK_PROSPERITY_LOSS);
		}
		Changes.owner(w, p, horde.id);
		leaveRuin(w, p, w.log(new Event.SiegeWon(w.now(), p.id, horde.id, months, true, capital)));
	}

	/**
	 * After a sack, a province at devastation 50 or more that still has prosperity 4 or more gains
	 * a RUIN of tier clamp(1 + prosperity / 3, 1, 4).
	 */
	private static void leaveRuin(World w, Province p, int event) {
		if (p.devastation >= WarTuning.RUIN_DEVASTATION && p.prosperity >= WarTuning.RUIN_MIN_PROSPERITY) {
			int tier = Math.clamp(WarTuning.RUIN_TIER_BASE + p.prosperity / WarTuning.RUIN_TIER_DIVISOR,
					WarTuning.SITE_TIER_MIN, WarTuning.SITE_TIER_MAX);
			p.addSite(new Site(SiteKind.RUIN, tier, w.now(), event, p.prosperity));
		}
	}

	/**
	 * Horde land goes to the besieger if it has a core there, else its lowest-id ally with one,
	 * else the besieger.
	 */
	private static Realm heirToHordeLand(World w, Province p, Realm besieger) {
		if (p.cores.contains(besieger.id)) {
			return besieger;
		}
		for (int ally : besieger.alliances) {
			if (w.alive(ally) && p.cores.contains(ally)) {
				return w.realm(ally);
			}
		}
		return besieger;
	}
}
