package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Tx;

/**
 * What the band carried out of the sites it emptied, and their sale (code design wants, section 7):
 * facts that follow from the deeds that emptied and sold them.
 */
final class Finds {
	/** A thing found, by its id {@code e{site's cause}-{n}}. */
	record Find(String id, String what, String buyer, int worth, int claimant, int owed) {
	}

	private Finds() {
	}

	/** The things of every site the band emptied, but those it sold. */
	static List<Find> held(World w, Ledger ledger) {
		List<Deeds.Deed> deeds = ledger.done.stream().map(Ledger.Done::deed).toList();
		List<Find> out = new ArrayList<>();
		for (Deeds.Deed d : deeds) {
			if (d.kind() == Deeds.Kind.EMPTY_SITE) {
				List<Holds.Thing> things = Holds.of(w, Traces.site(w, d.target()), false).things();
				for (int i = 0; i < things.size(); i++) {
					Holds.Thing t = things.get(i);
					String id = "e" + d.target() + "-" + (i + 1);
					if (deeds.stream().noneMatch(s -> (s.kind() == Deeds.Kind.SOLD || s.kind() == Deeds.Kind.BROUGHT)
							&& id.equals(s.want()))) {
						out.add(new Find(id, t.what(), t.buyer(), t.worth(), t.claimant(), t.owed()));
					}
				}
			}
		}
		return out;
	}

	/**
	 * "{what} (id); the {buyer} buys such things": its worth is what a buyer offers (people,
	 * section 3).
	 */
	static String said(Find f) {
		return f.what() + " (" + f.id() + "); the " + f.buyer() + " buys such things";
	}

	/**
	 * sell: to an officer of the office that buys such things, at its worth by their nature, from
	 * the town; to the one whose thing it was, at what their want gives, with regard; a relic so
	 * brought home enters the chronicle (code design stage 10, section 6).
	 */
	static Map<String, Object> sell(Tx tx, long cid, World w, int here, Bridge.Act a) {
		Knowledge k = Knowledge.party(tx, cid);
		List<Find> held = held(w, k.ledger());
		Find f = held.stream().filter(x -> x.id().equalsIgnoreCase(String.valueOf(a.find()))).findFirst()
				.orElseThrow(() -> Refs.refused("find", "a find the band carries, by its id", a.find(),
						held.stream().map(Find::id).toList()));
		People.Who who = People.who(tx, cid, w, "to", a.to(), null, null);
		Deeds.check(who.place(w) == here, "to", "Sell only to someone where the band is. " + Bargain.here(w, here));
		Wants.Want want = Wants.of(k, here).stream().filter(x -> x.end() == Wants.End.BRING
				&& x.about().equals(f.what()) && who.person() != null && x.holder().person() == who.person().id)
				.findFirst().orElse(null);
		int gp;
		Deeds.Deed d;
		Relics.Relic relic = Relics.of(w, Traces.site(w, Integer.parseInt(f.id().substring(1, f.id().indexOf('-')))))
				.stream().filter(x -> x.thing().what().equals(f.what())).findFirst().orElse(null);
		if (want != null) {
			gp = want.gp();
			Realm r = want.holder().realm(w);
			d = Deeds.made(tx, cid, w, relic != null ? Deeds.Kind.BROUGHT : Deeds.Kind.SOLD, here,
					want.payer() == null ? gp : -gp, r == null ? World.NONE : r.id,
					r == null ? 0 : relic != null ? Relics.STANDING : Deeds.LAIR_STANDING,
					relic != null ? relic.name() + " home to " + who.said(w) : who.said(w), null);
		} else {
			String office = who.local() == null ? null : who.local().role().name().toLowerCase();
			Deeds.check(f.buyer().equals(office), "to", (who.local() == null ? who.person().name : "The " + office)
					+ " does not buy such things: the " + f.buyer() + " does.");
			gp = (int) Math.round(f.worth() * Nature.dealing(who.local().temper()));
			d = Deeds.made(tx, cid, w, Deeds.Kind.SOLD, here, gp, World.NONE, 0, who.said(w), null);
		}
		int first = w.log.size();
		WorldStore.act(tx, cid, d.on(f.id()));
		WorldSync.months(tx, cid, w, first);
		Work.credit(tx, cid, gp, who.said(w));
		var m = new LinkedHashMap<String, Object>();
		m.put("sold", f.what());
		m.put("to", who.said(w));
		m.put("pay", Map.of("gp", gp, "from", want == null ? "the town of " + w.provinces[here].name
				: want.payer() == null ? want.from() : want.payer().name));
		m.put("standing", d.standing() == 0 ? null : w.realm(d.realm()).name + ": +" + d.standing());
		m.put("chronicle", w.log.size() == first ? null : Dates.line(w, w.log.events().get(first)));
		m.values().removeIf(v -> v == null);
		return m;
	}
}
