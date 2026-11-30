package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.narrative.NarrativeService;
import se.hirt.mcp.rpg.economy.AccountService;
import se.hirt.mcp.rpg.economy.CashFlowService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.rules.Money;

/**
 * Promises are the engine's quests (code design kernel, A0): work promised, or a standing offer
 * met, is a quest bound to the want it answers; its status is its state, and what it gives, what
 * was paid on it and the deed that did it are in its rewards. Wages and retainers are cash flows on
 * it. This class is a view over them; it stores nothing of its own.
 */
final class Promises {
	static final String REFUSED = ":no", BY_RULE = "MECHANICAL_CONSEQUENCE";
	static final int DAYS_A_WEEK = 7;

	/** A promise's terms; BREAK is the band's word broken. */
	enum Term {
		WORK, ADVANCE, RATE, RETAINER, SERVICE, LEAVE, HIRE, SILENCE, PEACE, BREAK;

		String word() {
			return name().toLowerCase();
		}
	}

	/**
	 * A bound quest: its ref and want, status, what it gives in copper (a sword's day for a wage),
	 * paid so far, the paying realm or NONE and in words, the regard its pay brings, and the band's
	 * deed that did it (its event, or NONE with the province where it was done; NONE both while
	 * open).
	 */
	record Work(String quest, String want, String status, long cp, long paid, int payer, String from, int standing,
			int event, int doneAt) {
		Leads.Id id() {
			return Leads.Id.parse(want);
		}

		Holder holder() {
			return id().holder();
		}

		boolean open() {
			return status.equals("ACCEPTED") && doneAt == World.NONE;
		}

		/** What the holder still owes the band for work done. */
		long due() {
			return status.equals("ACCEPTED") && doneAt != World.NONE ? Math.max(0, cp - paid) : 0;
		}

		Map<String, Object> rewards() {
			var m = new LinkedHashMap<String, Object>();
			m.put("cp", cp);
			m.put("paid", paid);
			m.put("payer", payer);
			m.put("from", from);
			m.put("standing", standing);
			m.put("event", event);
			m.put("done_at", doneAt);
			return m;
		}
	}

	private Promises() {
	}

	/** The band's bound quests, in the order made. */
	static List<Work> of(Tx tx, long cid) {
		List<Work> out = new ArrayList<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			Row q = tx.get("quest", Ref.id(b.engineRef(), "quest"));
			Map<?, ?> r = (Map<?, ?>) q.map("payload_json").get("rewards");
			out.add(new Work(b.engineRef(), b.worldRef(), q.str("status"), ((Number) r.get("cp")).longValue(),
					((Number) r.get("paid")).longValue(), number(r, "payer"), (String) r.get("from"),
					number(r, "standing"), number(r, "event"), number(r, "done_at")));
		}
		return out;
	}

	private static int number(Map<?, ?> r, String key) {
		return ((Number) r.get(key)).intValue();
	}

	/** The open promise on the want, or null. */
	static Work open(Tx tx, long cid, String want) {
		return of(tx, cid).stream().filter(x -> x.want.equals(want) && x.open()).findFirst().orElse(null);
	}

	/** A quest for a want, bound to it: promised, or made when a standing offer is met. */
	static String quest(Tx tx, long cid, World w, Wants.Want want, long cp, String status) {
		Realm payer = want.payer();
		var changes = new LinkedHashMap<String, Object>(Map.of("title", want.cause(), "objective", want.cause(),
				"status", status, "notes", "paid where " + want.holder().words(w) + " knows it done"));
		changes.put("rewards", new Work(null, want.id(), status, cp, 0, payer == null ? World.NONE : payer.id,
				want.from(), 0, World.NONE, World.NONE).rewards());
		String ref = (String) NarrativeService.applyOne(tx, cid, "QUEST", null, changes, BY_RULE).get("ref");
		Binds.insert(tx, cid, Binds.Kind.WORK, ref, want.id(), "");
		return ref;
	}

	/** The quest's status and rewards rewritten. */
	static void set(Tx tx, long cid, Work x, String status) {
		NarrativeService.applyOne(tx, cid, "QUEST", x.quest, Map.of("status", status, "rewards", x.rewards()), BY_RULE);
		if (!status.equals("ACCEPTED") || x.doneAt() != World.NONE) {
			ended(tx, cid, x.quest());
		}
	}

	/** A promise kept, broken or lapsed takes its daily wage with it. */
	static void ended(Tx tx, long cid, String quest) {
		tx.query("SELECT id FROM cash_flow WHERE campaign_id = ? AND active = 1 AND "
				+ "json_extract(condition_json, '$.quest') = ?", cid, quest)
				.forEach(f -> tx.update(AccountService.CASH_FLOW, f.id(), Map.of("active", 0)));
	}

	/**
	 * A promise's terms in one sentence (point 6): what the one who promised says, and what the
	 * engine pays by: by the day for each sword with the band, or once, where the holder knows the
	 * work done.
	 */
	static String terms(boolean daily, long cp, String from, String holder, int swords) {
		return daily
				? Money.format(cp) + " a sword a day from " + from + ", paid at the start of each day while the work "
						+ "stands, for the swords with the band that day: " + Money.format(cp * swords) + " for "
						+ swords + (swords == 1 ? " sword" : " swords")
				: Money.format(cp) + " from " + from + ", paid once " + holder + " knows the work done";
	}

	/** Whether a row's field names a want. */
	static boolean want(String s) {
		return s != null && s.matches("[a-z]+:p\\d+:.+");
	}

	/** Whether someone was paid for silence about the event, and keeps it. */
	static boolean silenced(Ledger ledger, int event) {
		return ledger.done.stream().anyMatch(d -> d.deed().kind() == Deeds.Kind.PROMISE
				&& (Noun.EVENT + event).equals(d.deed().what()) && Term.SILENCE.word().equals(d.deed().how()));
	}

	/**
	 * What payers still owe the band for work done, as wants of the one owed (code design kernel,
	 * A3 row 4: a want stands).
	 */
	static List<Wants.Want> debts(Tx tx, long cid, World w) {
		return of(tx, cid).stream().filter(x -> x.due() > 0)
				.map(x -> new Wants.Want(x.want, Wants.Kind.GAIN, Wants.End.CLAIM, x.holder(), 2,
						w.provinces[x.id().place()].name, "Owes the band " + Money.format(x.due()) + " for work done.",
						x.id().province(), (int) (x.due() / Money.GP), w.realm(x.payer), x.from, "it is remembered",
						List.of()))
				.toList();
	}

	/**
	 * The engine changed a bound quest (code design stage 5a, section 2): completed only once its
	 * pay is in; dropped while open, the band's word is broken, and its holder thinks the less of
	 * it once they know.
	 */
	static void onQuest(Tx tx, long cid, long questId, String status) {
		Work x = of(tx, cid).stream().filter(q -> q.quest().equals(Ref.of("quest", questId))).findFirst().orElse(null);
		if (x == null) {
			return;
		}
		if (status.equals("COMPLETED") && (x.doneAt() == World.NONE || x.cp() > x.paid())) {
			throw RpgException.notAllowed("This quest is the band's promise on " + x.want()
					+ ": it is completed when its holder has paid for the work done.");
		}
		if (!status.equals("ACCEPTED")) {
			ended(tx, cid, x.quest());
		}
		if (x.doneAt() == World.NONE && (status.equals("FAILED") || status.equals("ABANDONED"))) {
			World w = WorldStore.world(tx, cid);
			Realm r = x.holder().realm(w);
			int first = w.log.size();
			WorldStore.act(tx, cid,
					Deeds.of(tx, cid, w, Deeds.Kind.PROMISE, null, x.holder().key(w), x.want(), 0, 0,
							r == null ? World.NONE : r.id, r == null ? 0 : Follow.wronged(x.holder().temper(w)),
							Term.BREAK.word(), " broke its word to " + x.holder().words(w) + ".", Deeds.Seen.NAMED));
			WorldSync.months(tx, cid, w, first);
			if (x.paid() > 0) {
				// What was paid ahead is a debt of the band's: a cash flow that ends when it is paid back.
				CashFlowService.define(tx, tx.get("campaign", cid), cid,
						Map.of("name", "Advance back to " + x.from() + " (" + x.quest() + ")", "kind", "MONEY", "from",
								Ref.of(Ref.CHARACTER, Kernel.pc(tx, cid).id()), "to", "WORLD", "amount", x.paid(),
								"cap", x.paid(), "schedule", Map.of("kind", "DAILY", "minute_of_day", 0)));
			}
		}
	}
}
