package lore.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.world.WorldService;

/**
 * What follows a deed and each day's turn (code design kernel, A3 step 3), reading only the
 * ledgers. Row 1 (a witness knows it) is Knowledge's; row 2 (a harm ends a den) is Deeds.apply's;
 * rows 3, 4, 5, 6 and 7 are here or call here.
 */
final class Follow {
	static final int BROKEN = 10, BROKEN_WRATHFUL = 15, BROKEN_PATIENT = 5;

	private Follow() {
	}

	static List<String> run(Tx tx, long cid, World w) {
		List<String> out = new ArrayList<>(due(tx, cid, w));
		out.addAll(Hire.leave(tx, cid, w));
		return out;
	}

	/**
	 * Row 3: one who comes to know that what was asked of the band is done, with the band before
	 * them in their town, gives what they owe, as much as their purse holds; the rest they owe. A
	 * fallen crown pays nothing.
	 */
	private static List<String> due(Tx tx, long cid, World w) {
		List<String> out = new ArrayList<>();
		int here = WorldSync.here(tx, cid);
		List<Long> at = WorldService.lineage(tx, tx.get("campaign", cid).lng("current_location_id"));
		Map<String, Long> bound = WorldSync.bound(tx, cid);
		Ledger ledger = WorldStore.ledger(tx, cid);
		for (Promises.Work x : Promises.of(tx, cid)) {
			Realm r = w.realm(x.payer());
			Holder h = x.holder();
			boolean before = at.contains(WorldSync.end(bound, h.province()))
					|| r != null && at.contains(WorldSync.end(bound, r.capital));
			boolean knows = x.event() == World.NONE ? x.doneAt() == here
					: ledger.done.stream().filter(d -> d.event() == x.event()).findFirst()
							.map(d -> Knowledge.knows(Knowledge.of(tx, cid, here, World.NONE, null, false), d))
							.orElse(false);
			int gp = r == null ? x.due() : Math.min(x.due(), r.treasury);
			if (x.due() == 0 || r != null && !r.alive || !before || !knows || gp <= 0) {
				continue;
			}
			String line = "The band was paid " + gp + " gp by " + x.from() + " for " + x.want()
					+ (gp < x.due() ? ", short of " + (x.due() - gp) : "") + ".";
			int first = w.log.size();
			WorldStore.act(tx, cid,
					pay(tx, cid, w, h.key(w), x.want(), gp, x.payer(), gp == x.due() ? x.standing() : 0, line));
			WorldSync.months(tx, cid, w, first);
			Promises.Work paid = new Promises.Work(x.quest(), x.want(), x.status(), x.gp(), x.paid() + gp, x.payer(),
					x.from(), x.standing(), x.event(), x.doneAt());
			Promises.set(tx, cid, paid, paid.due() == 0 ? "COMPLETED" : "ACCEPTED");
			out.add(line);
		}
		return out;
	}

	/**
	 * Rows 5 and 6: one who is given what they want, or told what they want to know, gives what
	 * their want gives, there and then: the deed of their giving, the coin in the band's purse.
	 */
	static Deeds.Deed gives(Kernel.Call c, String holder, int gp, Realm payer, String from, String about) {
		return pay(c.tx(), c.cid(), c.w(), holder, null, payer == null ? gp : Math.min(gp, payer.treasury),
				payer == null ? World.NONE : payer.id, 0, "The band was paid by " + from + " for " + about + ".");
	}

	private static Deeds.Deed pay(
		Tx tx, long cid, World w, String holder, String want, int gp, int payer, int standing, String line) {
		Kernel.credit(tx, cid, gp, line);
		return Deeds.of(tx, cid, w, Deeds.Kind.GIVE, holder, Things.BAND, want, gp, 0, payer, standing, null, line,
				Deeds.Seen.NAMED);
	}

	/**
	 * Row 4: how far one who learns they were wronged, or a promise to them broken, thinks the less
	 * of the band, by their nature.
	 */
	static int wronged(Set<Trait> temper) {
		List<String> rules = Nature.rules(temper);
		return -(rules.contains(Nature.rule(Trait.WRATHFUL)) ? BROKEN_WRATHFUL
				: rules.contains(Nature.rule(Trait.PATIENT)) ? BROKEN_PATIENT : BROKEN);
	}
}
