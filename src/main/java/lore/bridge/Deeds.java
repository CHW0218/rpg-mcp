package lore.bridge;

import java.util.List;
import java.util.Map;
import lore.strategic.companies.CompaniesTuning;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.people.Succession;
import lore.strategic.shared.Changes;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.protocol.Violation;
import se.hirt.mcp.rpg.rules.Money;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * The five deeds as rows (code design kernel, A2): a deed is applied to the world once its month
 * has run, at once in play and at the same point in a rebuild. Only a deed or the world's month
 * changes state.
 */
final class Deeds {
	static final int STANDING_LIMIT = 100;
	/** The doer of a death the engine caused without the band. */
	static final String FATE = "fate", GM = "the game master";

	enum Kind {
		GIVE, TAKE, HARM, PROMISE, TELL
	}

	/** Whether anyone who lived saw it done, and how the band was known (stage 8, section 5). */
	enum Seen {
		NAMED, STRANGERS, UNSEEN
	}

	/**
	 * A deed: {@code who} the player character's name; {@code doer} null for the band, else the key
	 * of the one who did it; {@code to} the key of whom or what it was done to; {@code what} a
	 * thing, a want or an event; {@code coin} copper that passed or is owed; {@code amount} how far
	 * (unrest, siege months) or a term's figure; {@code place} the province it was done in;
	 * {@code realm} whose treasury or regard it moves, by {@code standing} once that realm's court
	 * knows it; {@code how} the game master's words or a promise's term; {@code text} its words
	 * after the doer.
	 */
	record Deed(Kind kind, int month, int day, String who, String doer, String to, String what, long coin, int amount,
			int place, int realm, int standing, String how, String text, Seen seen) {
		boolean band() {
			return doer == null;
		}

		/** As if nobody saw it: silence was bought. */
		Deed hushed() {
			return new Deed(kind, month, day, who, doer, to, what, coin, amount, place, realm, standing, how, text,
					Seen.UNSEEN);
		}

		/** Logged in the chronicle: what moves things or people, a broken word and a lie. */
		boolean logged() {
			return Redress.HOW.equals(how) || switch (kind) {
			case GIVE, TAKE, HARM -> true;
			case PROMISE -> Promises.Term.BREAK.word().equals(how);
			case TELL -> what.startsWith(Noun.LIE);
			};
		}
	}

	private Deeds() {
	}

	/** A deed of {@code doer} (null: the band) in the world's current month, today, done here. */
	static Deed of(
		Tx tx, long cid, World w, Kind kind, String doer, String to, String what, long coin, int amount, int realm,
		int standing, String how, String text, Seen seen) {
		int day = (int) (Math.floorMod(GameTime.currentSeq(tx, cid), WorldStore.MINUTES_PER_MONTH)
				/ WorldStore.MINUTES_PER_DAY);
		return new Deed(kind, w.month, day, Kernel.pc(tx, cid).str("name"), doer, to, what, coin, amount,
				WorldSync.here(tx, cid), realm, standing, how, text, seen);
	}

	/**
	 * The one place a deed changes the world, in play and in a rebuild alike (code design kernel,
	 * A3 row 2: a harm that leaves a den, a siege or a trouble without its cause tells the
	 * simulation). Returns the event it logged, or NONE.
	 */
	static int apply(World w, Deed d) {
		int event = d.logged() ? w.log(Traces.of(w, d)) : World.NONE;
		if (d.to != null && d.to.startsWith("local:")
				&& (Promises.Term.HIRE.word().equals(d.how) || d.kind == Kind.HARM && FATE.equals(d.doer))) {
			w.vacated.putIfAbsent(d.to, d.month);
		}
		Realm r = w.realm(d.realm);
		if ((d.kind == Kind.GIVE || d.kind == Kind.TAKE) && r != null && d.coin > 0) {
			// A realm's treasury is the simulation's coin, one to one with gold (code design kernel, A0).
			int gp = (int) (d.coin / Money.GP);
			r.treasury += d.kind == Kind.TAKE || !d.band() ? -gp : gp;
		}
		String[] k = d.kind == Kind.HARM ? d.to.split(":") : new String[] {""};
		switch (k[0]) {
		case Noun.PERSON -> slay(w, w.person(Integer.parseInt(k[1])));
		case Noun.DEN -> {
			Province p = w.provinces[Integer.parseInt(k[1])];
			if (k[2].equals(Noun.LAIR)) {
				p.setLairTier(p.lair().tier() - 1);
				p.addDevastation(-CompaniesTuning.LAIR_CLEAR_DEVASTATION);
			} else {
				Troubles.end(w, p, TroubleKind.valueOf(k[2].toUpperCase()), Event.Ending.PARTY, World.NONE);
			}
		}
		case Noun.TOWN -> Changes.unrest(w, w.provinces[Integer.parseInt(k[1])], d.amount);
		case Noun.HOST -> w.provinces[d.place].siege.months = Math.max(0, w.provinces[d.place].siege.months + d.amount);
		default -> {
			// What no rule covers changes nothing but what people know (code design kernel, B3).
		}
		}
		return event;
	}

	/**
	 * A ruler dies by the rule for it, a general or leader by Changes.kill, kin or an exile is
	 * removed.
	 */
	private static void slay(World w, Person p) {
		Realm r = People.serving(w, p);
		if (r != null && r.ruler == p.id && r.kind.landed()) {
			Succession.rulerDied(w, r);
		} else if (r != null && (r.ruler == p.id || r.generals.contains(p.id))) {
			Changes.kill(w, r, p);
		} else {
			p.alive = false;
			if (r != null) {
				r.kin.remove((Integer) p.id);
			}
		}
	}

	/** The campaign's deeds in the order they are applied. */
	static List<Deed> rows(Tx tx, long cid) {
		return tx.query("SELECT * FROM lore_deed WHERE campaign_id = ? ORDER BY month, seq", cid).stream()
				.map(Deeds::of).toList();
	}

	static Deed of(Row r) {
		Map<String, Object> p = r.map("payload_json");
		return new Deed(Kind.valueOf(r.str("kind")), r.integer("month"), number(p, "day"), (String) p.get("who"),
				(String) p.get("doer"), (String) p.get("to"), (String) p.get("what"),
				((Number) p.get("coin")).longValue(), number(p, "amount"), number(p, "place"), number(p, "realm"),
				number(p, "standing"), (String) p.get("how"), (String) p.get("text"),
				Seen.valueOf((String) p.get("seen")));
	}

	/** A deed that moves a realm's regard; work is counted by its pay (code design kernel, A3). */
	static boolean counts(Deed d) {
		return d.realm != World.NONE && d.standing != 0 && !(d.kind == Kind.HARM && d.coin > 0);
	}

	/** By name, a part of it only one realm has, or `realm:{id}`; else refused with the nearest. */
	static Realm realm(World w, String ref) {
		return People.realm(w, ref).orElseThrow(() -> Refs.refused("realm", "a realm's name, a part of it or realm:N",
				ref, w.realms.stream().map(r -> r.name).toList()));
	}

	/** A call the server could not understand (code design kernel, B4). */
	static void check(boolean ok, String param, String message) {
		if (!ok) {
			throw RpgException.validation(List.of(new Violation("params." + param, "WORLD_BOUND", message)));
		}
	}

	private static int number(Map<String, Object> payload, String key) {
		return ((Number) payload.get(key)).intValue();
	}
}
