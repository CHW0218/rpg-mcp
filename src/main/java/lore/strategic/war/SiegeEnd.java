package lore.strategic.war;

import lore.strategic.kernel.AddCore;
import lore.strategic.kernel.ChangeController;
import lore.strategic.kernel.ChangeOwner;
import lore.strategic.kernel.CreateSite;
import lore.strategic.kernel.Effects;
import lore.strategic.kernel.Relations;
import lore.strategic.kernel.Unrest;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.World;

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
		if (owner != null && owner.kind == RealmKind.HORDE) {
			Realm heir = heirToHordeLand(w, p, besieger);
			Effects.apply(w, new ChangeOwner(p.id, heir.id));
			Effects.apply(w, new AddCore(p.id, heir.id));
		} else if (owner != null && !Relations.hostile(w, besieger.id, owner.id)) {
			// The owner itself, or a realm that is not its enemy, has driven out the occupier.
			Effects.apply(w, new ChangeController(p.id, owner.id));
		} else {
			Effects.apply(w, new ChangeController(p.id, besieger.id));
		}
		if (!retakenCore) {
			p.damage(WarTuning.SACK);
			Unrest.add(w, p, WarTuning.SACK_UNREST);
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
		Effects.apply(w, new ChangeOwner(p.id, horde.id));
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
			Effects.apply(w, new CreateSite(p.id, new Site(SiteKind.RUIN, tier, w.now(), event)));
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
