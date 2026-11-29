package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.narrative.NarrativeService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;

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
		WORK, ADVANCE, RATE, RETAINER, SERVICE, LEAVE, HIRE, SILENCE, BREAK;

		String word() {
			return name().toLowerCase();
		}
	}

	/**
	 * A bound quest: its ref and want, status, what it gives (a sword a day for a wage), paid so
	 * far, the paying realm or NONE and in words, the regard its pay brings, and the band's deed
	 * that did it (its event, or NONE with the province where it was done; NONE both while open).
	 */
	record Work(String quest, String want, String status, int gp, int paid, int payer, String from, int standing,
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
		int due() {
			return status.equals("ACCEPTED") && doneAt != World.NONE ? Math.max(0, gp - paid) : 0;
		}

		Map<String, Object> rewards() {
			var m = new LinkedHashMap<String, Object>();
			m.put("gp", gp);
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
			out.add(new Work(b.engineRef(), b.worldRef(), q.str("status"), number(r, "gp"), number(r, "paid"),
					number(r, "payer"), (String) r.get("from"), number(r, "standing"), number(r, "event"),
					number(r, "done_at")));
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
	static String quest(Tx tx, long cid, World w, Wants.Want want, int gp, String status) {
		Realm payer = want.payer();
		var changes = new LinkedHashMap<String, Object>(Map.of("title", want.cause(), "objective", want.cause(),
				"status", status, "notes", "paid where " + want.holder().words(w) + " knows it done"));
		changes.put("rewards", new Work(null, want.id(), status, gp, 0, payer == null ? World.NONE : payer.id,
				want.from(), 0, World.NONE, World.NONE).rewards());
		String ref = (String) NarrativeService.applyOne(tx, cid, "QUEST", null, changes, BY_RULE).get("ref");
		Binds.insert(tx, cid, Binds.Kind.WORK, ref, want.id(), "");
		return ref;
	}

	/** The quest's status and rewards rewritten. */
	static void set(Tx tx, long cid, Work x, String status) {
		NarrativeService.applyOne(tx, cid, "QUEST", x.quest, Map.of("status", status, "rewards", x.rewards()), BY_RULE);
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
						w.provinces[x.id().place()].name, "Owes the band " + x.due() + " gp for work done.",
						x.id().province(), x.due(), w.realm(x.payer), x.from, "it is remembered", List.of()))
				.toList();
	}
}
