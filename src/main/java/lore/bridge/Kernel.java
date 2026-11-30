package lore.bridge;

import se.hirt.mcp.rpg.protocol.RpgException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.ground.Ground;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.dice.RollService;
import se.hirt.mcp.rpg.economy.AccountService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * One pipeline for every deed (code design kernel, A3): check, carry out, follow, report. A deed on
 * anything gets an answer in the world's terms; what no rule covers is recorded as done, with who
 * saw it, so that it is known and can be told of.
 */
final class Kernel {
	static final String NOTHING = "nothing came of it";
	private static final List<String> DEEDS = List.of("give", "take", "harm", "promise", "tell", "meet", "describe");

	/** A call: its transaction, campaign, world, rules, dice and params. */
	record Call(Tx tx, long cid, World w, RulesData rules, RollService roller, Bridge.Act a) {
		int here() {
			return WorldSync.here(tx, cid);
		}

		Ledger ledger() {
			return WorldStore.ledger(tx, cid);
		}

		Noun to() {
			return Noun.of(tx, cid, w, a.to());
		}

		/** A deed of the band on {@code to}, as this call states how and who saw. */
		Deeds.Deed deed(
			Deeds.Kind kind, Noun to, String what, long coin, int amount, int realm, int standing, String text) {
			return Deeds.of(tx, cid, w, kind, null, to == null ? null : to.key(), what, coin, amount, realm, standing,
					a.how(), text, seen());
		}

		/**
		 * Kernel A3 row 1: those who witness it know it, by the name they have for the band. Openly
		 * or by force it is seen; by stealth only if the game master says so.
		 */
		Deeds.Seen seen() {
			boolean seen = a.seen() != null ? a.seen() : !"stealth".equalsIgnoreCase(a.by());
			return !seen ? Deeds.Seen.UNSEEN
					: "strangers".equalsIgnoreCase(a.knownAs()) ? Deeds.Seen.STRANGERS : Deeds.Seen.NAMED;
		}
	}

	private Kernel() {
	}

	static Map<String, Object> act(Call c) {
		String deed = String.valueOf(c.a().deed()).toLowerCase();
		return switch (deed) {
		case "give" -> Dealing.give(c);
		case "take" -> Dealing.take(c);
		case "harm" -> harm(c);
		case "promise" -> Promising.promise(c);
		case "tell" -> tell(c);
		case "meet" -> People.meet(c);
		case "describe" -> Flesh.describe(c.tx(), c.cid(), c.w(), c.a());
		default -> throw Refs.refused("deed", "give, take, harm, promise or tell; meet to look, describe to write",
				deed, DEEDS);
		};
	}

	/** Carry out, follow, report: the rows, the months they close, the rules that follow. */
	static Map<String, Object> carry(Call c, String did, Deeds.Deed ... deeds) {
		return since(c, c.w().log.size(), did, deeds);
	}

	/**
	 * As carry, with the events since {@code first}: those an engine operation of the deed
	 * recorded.
	 */
	static Map<String, Object> since(Call c, int first, String did, Deeds.Deed ... deeds) {
		World w = c.w();
		for (Deeds.Deed d : deeds) {
			WorldStore.act(c.tx(), c.cid(), d);
		}
		WorldSync.months(c.tx(), c.cid(), w, first);
		var m = new LinkedHashMap<String, Object>();
		m.put("did", did);
		m.put("events", w.log.events().subList(first, w.log.size()).stream().filter(WorldView::shown)
				.map(e -> said(c, e)).toList());
		List<String> then = new ArrayList<>(
				java.util.Arrays.stream(deeds).filter(d -> !d.band()).map(Deeds.Deed::text).toList());
		then.addAll(Follow.run(c.tx(), c.cid(), w));
		m.put("then", then);
		Realm r = deeds.length == 0 ? null : w.realm(deeds[0].realm());
		if (r != null) {
			m.put("standing",
					r.name + " is "
							+ WorldView.Scale.REGARD
									.word(Knowledge.regard(Knowledge.learned(c.tx(), c.cid())).getOrDefault(r.id, 0))
							+ " to the band");
		}
		m.values().removeIf(v -> v instanceof List<?> l && l.isEmpty());
		return m;
	}

	/**
	 * An event as it is known: a deed of the band's that was not seen by its name, as others tell
	 * it.
	 */
	private static String said(Call c, Event e) {
		return c.ledger().done.stream().filter(d -> d.deed().band() && d.event() == c.w().log.events().indexOf(e))
				.findFirst().map(d -> Dates.when(c.w(), e) + ": " + Traces.told(c.w(), d.deed(), (Event.Deed) e))
				.orElse(Dates.line(c.w(), e));
	}

	/** An answer that changed nothing, and why. */
	static Map<String, Object> nothing(String why) {
		return new LinkedHashMap<>(Map.of("did", NOTHING, "because", why));
	}

	/** Why the band cannot do it to {@code n} from here, or null: it is not where the band is. */
	static String away(Call c, Noun n) {
		if (n instanceof Noun.Someone s && s.who().person() != null && !s.who().person().alive) {
			return s.who().person().name + " is dead";
		}
		int at = n.province(c.w()), here = c.here();
		return at == here ? null : n.name(c.w()) + (at == World.NONE ? " is nowhere the band can reach"
				: " is at " + c.w().provinces[at].name + ", " + Seasons.days(c.w(), here, at) + " days from here");
	}

	/**
	 * What no rule covers (code design kernel, B3): recorded as done, in the game master's words,
	 * with who saw it.
	 */
	static Map<String, Object> uncovered(Call c, Deeds.Kind kind, Noun n) {
		if (c.a().how() == null || c.a().how().isBlank()) {
			return nothing("no rule of the world answers " + kind.name().toLowerCase() + " on " + n.name(c.w())
					+ ": say what was done (how) and who saw (seen), and it is kept as done (for you, not the player)");
		}
		return carry(c, "done, as told; those who saw it tell it so",
				c.deed(kind, n, null, 0, 0, World.NONE, 0, " " + c.a().how() + "."));
	}

	/**
	 * harm: a person slain; the peace of a town troubled by {@code amount}; a host held back or a
	 * siege hastened. A den is not ended by saying so: its foes die or flee (Foes), a feud's heads
	 * promise peace (Promising).
	 */
	static Map<String, Object> harm(Call c) {
		World w = c.w();
		Noun to = c.to();
		// Harm done at a den's site is done to its foes.
		Noun n = to instanceof Noun.Site s ? Noun.den(w, s.place()).orElse(to) : to;
		String away = n instanceof Noun.Group || n instanceof Noun.Town
				|| n instanceof Noun.Item i && i.thing().holder().equals(Things.BAND) ? null : away(c, n);
		if (away != null) {
			return nothing(away);
		}
		return switch (n) {
		case Noun.Someone s when s.who().person() != null -> {
			Realm r = People.serving(w, s.who().person());
			yield carry(c, "slain",
					c.deed(Deeds.Kind.HARM, n, null, 0, 0, r == null ? World.NONE : r.id,
							Follow.wronged(r == null ? null : w.person(r.ruler).temper),
							" slew " + s.who().person().name + "."));
		}
		case Noun.Den d -> nothing(d.trouble() == lore.strategic.model.TroubleKind.FEUD
				? "a feud ends when each of its two heads has promised peace (terms: peace)"
				: d.name(w) + " end when their foes are dead or have fled: meet them, and fight");
		case Noun.Town t when t.province() == c.here() || near(w.provinces[c.here()]).contains(t.province()) -> {
			Deeds.check(c.a().amount() != null && c.a().amount() > 0 && c.a().amount() <= Work.MAX_STIR, "amount",
					"amount is how far the peace of " + n.name(w) + " is troubled: 1 to " + Work.MAX_STIR + ".");
			yield carry(c, "the peace of " + n.name(w) + " is troubled", c.deed(Deeds.Kind.HARM, n, null, 0,
					c.a().amount(), World.NONE, 0, " stirred up " + n.name(w) + "."));
		}
		case Noun.Group g when w.provinces[c.here()].siege != null
				&& Ground.bands(w, c.here()).stream().anyMatch(b -> b.realm() == g.realm().id) ->
			Work.siege(c, g);
		case Noun.Matter m -> nothing("what is known is not hurt by blows: it is told, or kept quiet for coin");
		default -> uncovered(c, Deeds.Kind.HARM, n);
		};
	}

	/**
	 * tell: what the band knows, said to a person here or to the town; a want's id reports work by
	 * the day to its holder; {@code truth} false is a lie, weighed by the one who hears it.
	 */
	static Map<String, Object> tell(Call c) {
		World w = c.w();
		Noun n = c.to();
		if (!(n instanceof Noun.Someone || n instanceof Noun.Town)) {
			return nothing(n.name(w) + " has no ear for it: tell a person, or the town where the band is");
		}
		String away = away(c, n);
		if (away != null) {
			return nothing(away);
		}
		String what = String.valueOf(c.a().what());
		if (Boolean.FALSE.equals(c.a().truth())) {
			return Work.lie(c, n, what);
		}
		if (what.matches("[a-z]+:p\\d+:.+")) {
			return Work.report(c, n, what);
		}
		Noun.Matter m = Work.known(c.tx(), c.cid(), what);
		if (m.event() == World.NONE) {
			return nothing("the band does not know of " + what + ": what it has not learned it cannot tell");
		}
		return Work.tell(c, n, m);
	}

	/** The player character. */
	static Row pc(Tx tx, long cid) {
		return tx.queryOne("SELECT c.* FROM character c JOIN player_control_assignment a ON a.character_id = c.id "
				+ "WHERE a.campaign_id = ? AND a.active = 1 ORDER BY a.id LIMIT 1", cid).orElseThrow();
	}

	/**
	 * The one place where the world's coin and the band's meet (code design kernel, A0): {@code cp}
	 * into the player character's purse from {@code from}, or out of it, by the engine's own
	 * transfer. The simulation's coin counts one to one as gp (Deeds.apply).
	 */
	static void credit(Tx tx, long cid, long cp, String from) {
		String pc = Ref.of(Ref.CHARACTER, pc(tx, cid).id());
		if (cp != 0) {
			AccountService.transfer(tx, cid, cp > 0 ? "WORLD" : pc, cp > 0 ? pc : "WORLD", Math.abs(cp),
					(cp > 0 ? "from " : "to ") + from);
		}
	}

	/** The engine character of one the band deals with: made once, as meeting does. */
	static String character(Call c, People.Who who) {
		World w = c.w();
		if (who.local() != null) {
			Locals.Local l = who.local();
			return People.character(c.tx(), c.cid(), c.rules(), Binds.Kind.LOCAL, l.worldRef(), l.block(), l.byname(w),
					l.office(w), l.age(), l.province());
		}
		var p = who.person();
		String office = People.office(w, p);
		return People.character(c.tx(), c.cid(), c.rules(), Binds.Kind.PERSON, Noun.PERSON + ":" + p.id,
				People.block(w, p), p.name, office == null ? "holds no office" : office, p.age(w.month),
				People.where(w, p));
	}

	/** The band's coin in copper. */
	static long purse(Tx tx, long cid) {
		return pc(tx, cid).lng("money_cp");
	}

	/** The Intelligence of the one urged: their engine character's, else their stat block's. */
	static int intelligence(Call c, People.Who who) {
		Binds.Bind b = Binds.of(c.tx(), c.cid(),
				who.local() != null ? who.local().worldRef() : Noun.PERSON + ":" + who.person().id);
		if (b != null) {
			return c.tx().get("character", Ref.id(b.engineRef(), Ref.CHARACTER))
					.integer(se.hirt.mcp.rpg.rules.Ability.parse("INT").column());
		}
		String block = who.local() != null ? who.local().block() : People.block(c.w(), who.person());
		Object abilities = c.rules().find(block).orElseThrow().payload().get("abilities");
		return ((Number) ((Map<?, ?>) abilities).get("INT")).intValue();
	}

	/** The province's neighbours, as a list. */
	static List<Integer> near(Province p) {
		List<Integer> out = new ArrayList<>();
		for (int n : p.neighbors) {
			out.add(n);
		}
		return out;
	}

	/** Set by the test suite: a fault in a hook fails the test instead of being survived. */
	static final boolean STRICT = Boolean.getBoolean("lore.strict");

	private static final org.jboss.logging.Logger LOG = org.jboss.logging.Logger.getLogger(Kernel.class);

	/**
	 * A hook after the engine's own act. The world refusing (an {@link RpgException}) is an answer:
	 * the hook's writes are undone and the game master is told why. Anything else is a fault of
	 * ours: under test it fails the test; in play the act stands, the hook's writes are undone, the
	 * fault is logged with its stack, and the result says plainly that it is a fault, so that a
	 * play-test counts it. A fault is never turned into a quiet line.
	 */
	static List<String> after(Tx tx, long cid, java.util.function.Supplier<List<String>> hook) {
		List<List<String>> out = new ArrayList<>(List.of(List.of()));
		try {
			tx.undoneIfRefused(() -> out.set(0, hook.get()));
		} catch (RpgException e) {
			WorldStore.forget(cid);
			return List.of("The world did not follow this (for you, not the player): " + e.getMessage());
		} catch (RuntimeException e) {
			if (STRICT) {
				throw e;
			}
			LOG.error("World hook fault in campaign " + cid, e);
			WorldStore.forget(cid);
			return List.of("WORLD FAULT (for you, not the player; a fault of the server, logged): the world"
					+ " did not record this act. " + e);
		}
		return out.getFirst();
	}
}
