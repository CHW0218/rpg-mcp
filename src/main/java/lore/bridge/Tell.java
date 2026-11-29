package lore.bridge;

import java.util.Map;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Tx;

/**
 * tell (code design stage 8, section 3), and what the news is worth to a hearer who holds a want it
 * bears on and has not had it (code design people, section 2): open news a gold piece for each day
 * it is ahead of the road, at most 20; a closed matter of a realm theirs is at war with or claims
 * against, 40. Paid from their purse by their nature, as any payment.
 */
final class Tell {
	static final int GP_A_DAY = 1, MOST_OPEN = 20, CLOSED_GP = 40;

	private Tell() {
	}

	static Map<String, Object> tell(Tx tx, long cid, World w, Bridge.Act a) {
		int here = WorldSync.here(tx, cid);
		Deeds.Deed deed = Knowledge.tell(tx, cid, w, here, a);
		People.Who who = deed.reason() == null ? null : People.who(tx, cid, w, "to", a.to(), null, null);
		int gp = who == null ? 0 : worth(tx, cid, w, here, deed.target(), who);
		int first = w.log.size();
		WorldStore.act(tx, cid, deed);
		WorldSync.months(tx, cid, w, first);
		if (gp > 0) {
			Wants.Holder holder = holder(who, here);
			Realm payer = holder.realm(w) == null || Far.thin(holder.realm(w)) ? null : holder.realm(w);
			gp = Math.max(1, (int) Math.round(gp * Nature.dealing(holder.temper(w))));
			String from = payer == null ? "the town of " + w.provinces[here].name : payer.name;
			int paid = w.log.size();
			WorldStore.act(tx, cid,
					Deeds.made(tx, cid, w, Deeds.Kind.CLAIM, here, payer == null ? gp : -gp,
							payer == null ? World.NONE : payer.id, 0, from + ", for news", null)
							.on(new Leads.Id(Wants.Kind.WORD, here, "tell-e" + deed.target()).toString()));
			WorldSync.months(tx, cid, w, paid);
			Work.credit(tx, cid, gp, from);
		}
		Map<String, Object> m = Traces.changed(w, deed, first, Knowledge.regard(Knowledge.learned(tx, cid)));
		if (gp > 0) {
			m.put("worth", Map.of("gp", gp, "from", who.said(w)));
		}
		return m;
	}

	/** What the event is worth to the hearer before they are told it; 0 if nothing. */
	private static int worth(Tx tx, long cid, World w, int here, int event, People.Who who) {
		Wants.Holder holder = holder(who, here);
		Realm r = holder.realm(w);
		Knowledge k = Knowledge.of(tx, cid, here, r == null ? World.NONE : r.id,
				who.local() != null ? who.local().worldRef() : "person:" + who.person().id, false);
		Event e = w.log.events().get(event);
		if (k.has(event)) {
			return 0;
		}
		if (e.circle() == Event.Circle.CLOSED) {
			boolean against = r != null && e.namedRealms().stream().anyMatch(x -> WorldView.enemies(w, r).contains(x)
					|| r.claims.keySet().stream().anyMatch(q -> w.provinces[q].owner == x));
			return against ? CLOSED_GP : 0;
		}
		boolean bears = Wants.of(k, here).stream().filter(x -> x.holder().equals(holder)).anyMatch(x -> {
			String tag = Leads.Id.parse(x.id()).tag();
			return e.namedProvinces().contains(x.where())
					|| tag.matches("[pr]\\d+") && (tag.startsWith("p") ? e.namedProvinces() : e.namedRealms())
							.contains(Integer.parseInt(tag.substring(1)));
		});
		Knowledge.Known road = k.known(event);
		long ahead = road == null ? MOST_OPEN
				: Math.ceilDiv(road.arrival() - k.minute(), (long) WorldStore.MINUTES_PER_DAY);
		return bears ? (int) Math.min(MOST_OPEN, ahead * GP_A_DAY) : 0;
	}

	private static Wants.Holder holder(People.Who who, int here) {
		return who.local() != null ? Wants.Holder.of(who.local()) : new Wants.Holder(null, who.person().id, here);
	}
}
