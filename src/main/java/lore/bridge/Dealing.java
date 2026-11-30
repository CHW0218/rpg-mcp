package lore.bridge;

import java.util.List;
import java.util.Map;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.economy.AccountService;
import se.hirt.mcp.rpg.inventory.InventoryService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;

/**
 * give and take (code design kernel, A2, A0): a thing or coin passes to another with their consent,
 * or without its owner's. Things are the engine's items and pass by its transfer and trade; coin by
 * its transfers; a sale is the engine's trade. What passed is recorded here, whichever road it took
 * (Moves: the engine's own tools).
 */
final class Dealing {
	static final int COIN_PER_STANDING = 100, BROUGHT_STANDING = 10, KNOWN_STOLEN_SHARE = 2;

	private Dealing() {
	}

	static Map<String, Object> give(Kernel.Call c) {
		Bridge.Act a = c.a();
		Deeds.check(a.what() != null || a.coin() != null && a.coin() > 0, "what",
				"Say what is given: what (a thing's id or name) or coin (money: '1 gp 5 sp').");
		Noun n = c.to();
		String away = Kernel.away(c, n);
		if (away != null) {
			return Kernel.nothing(away);
		}
		if (a.what() == null) {
			return coin(c, n, a.coin());
		}
		Things.Thing t = thing(c, a.what());
		if (t == null) {
			return Kernel.nothing("what the band knows passes by telling it, not by giving");
		}
		if (!t.holder().equals(Things.BAND)) {
			return Kernel.nothing("the band does not hold " + t.what() + ": it " + t.lies());
		}
		People.Who who = n instanceof Noun.Someone s ? s.who()
				: n instanceof Noun.Group g ? new People.Who(null, c.w().person(g.realm().ruler)) : null;
		if (who == null) {
			return Kernel.uncovered(c, Deeds.Kind.GIVE, n);
		}
		boolean buys = who.local() != null && who.local().role().name().equalsIgnoreCase(t.buyer());
		if (wanted(c, who, t) == null && (buys || c.a().coin() != null)) {
			return sale(c, who, t, buys);
		}
		InventoryService.give(c.tx(), c.rules(), campaign(c), c.cid(), t.entry(), Kernel.character(c, who), 1, "given");
		return handed(c, who, t);
	}

	/**
	 * Coin to a realm's treasury, or into the hands of one the engine has made; else it leaves the
	 * band.
	 */
	private static Map<String, Object> coin(Kernel.Call c, Noun n, long cp) {
		if (Kernel.purse(c.tx(), c.cid()) < cp) {
			return Kernel.nothing("the band holds " + Money.format(Kernel.purse(c.tx(), c.cid())));
		}
		Binds.Bind b = realm(c.w(), n) == null && n instanceof Noun.Someone ? Binds.of(c.tx(), c.cid(), n.key()) : null;
		if (b != null) {
			AccountService.transfer(c.tx(), c.cid(), pc(c), b.engineRef(), cp, "given");
		} else {
			Kernel.credit(c.tx(), c.cid(), -cp, n.name(c.w()));
		}
		return Kernel.carry(c, "given", gave(c, n, cp));
	}

	/**
	 * Coin given to {@code n}: by the realm it pays into, a little regard for every gold hundred.
	 */
	static Deeds.Deed gave(Kernel.Call c, Noun n, long cp) {
		Realm r = realm(c.w(), n);
		return c.deed(Deeds.Kind.GIVE, n, null, cp, 0, r == null ? World.NONE : r.id,
				r == null ? 0 : (int) (cp / Money.GP / COIN_PER_STANDING),
				" gave " + Money.format(cp) + " to " + n.name(c.w()) + ".");
	}

	/** The realm whose treasury a noun's coin is: a realm, its officer or ruler, a town's owner. */
	private static Realm realm(World w, Noun n) {
		return switch (n) {
		case Noun.Group g -> g.realm();
		case Noun.Someone s -> holder(w, s.who()).realm(w);
		case Noun.Town t -> w.realm(w.provinces[t.province()].owner);
		default -> null;
		};
	}

	/** A thing by id, inventory entry or name; null for what is not a thing. */
	static Things.Thing thing(Kernel.Call c, String ref) {
		return Things.of(c.tx(), c.cid(), c.w()).stream()
				.filter(t -> t.id().equalsIgnoreCase(ref) || ref.equals(t.entry()) || Refs.match(t.what(), ref) > 0)
				.findFirst().orElse(null);
	}

	/** The want of {@code who} to have the thing back, or null. */
	private static Wants.Want wanted(Kernel.Call c, People.Who who, Things.Thing t) {
		Holder holder = holder(c.w(), who);
		return Wants.of(Knowledge.party(c.tx(), c.cid()), c.here(), List.of(t)).stream()
				.filter(x -> x.end() == Wants.End.BRING && x.holder().equals(holder) && x.about().equals(t.what()))
				.findFirst().orElse(null);
	}

	/**
	 * A thing now in the hands of {@code who}: to one who wanted it back, brought home (they give
	 * what their want gives); else a gift.
	 */
	static Map<String, Object> handed(Kernel.Call c, People.Who who, Things.Thing t) {
		World w = c.w();
		Noun.Someone n = new Noun.Someone(who);
		Wants.Want wanted = wanted(c, who, t);
		Realm payer = wanted == null ? null : wanted.payer();
		Deeds.Deed gift = c.deed(Deeds.Kind.GIVE, n, t.id(), 0, 0, payer == null ? World.NONE : payer.id,
				wanted == null ? 0 : BROUGHT_STANDING,
				(wanted == null ? " gave " : " brought ") + t.what() + " to " + n.name(w) + ".");
		return wanted == null ? Kernel.carry(c, "given", gift)
				: Kernel.carry(c, "brought home", gift, Follow.gives(c, holder(w, who).key(w), wanted.gp() * Money.GP,
						payer, payer == null ? wanted.from() : payer.name, t.what()));
	}

	/**
	 * A sale (code design kernel, A0): whether they deal is the Influence rule; what it fetches is
	 * the engine's trade at the SRD's price for a treasure, and half from one who knows it is
	 * stolen.
	 */
	private static Map<String, Object> sale(Kernel.Call c, People.Who who, Things.Thing t, boolean buys) {
		Noun.Someone n = new Noun.Someone(who);
		Holder holder = holder(c.w(), who);
		boolean knows = Things.known(c.tx(), c.cid(), c.here(), n.key(), t);
		Consent.Grounds g = Promising.grounds(c, holder);
		if (buys) {
			g.serves().add("buys such things" + (knows ? ", knowing it is not the band's: for half" : ""));
		} else {
			g.worsens().add("does not buy such things: the " + t.buyer() + " does");
		}
		String request = "sell " + t.id();
		Consent.Answer ans = Promising.urge(c, who, n.key(), request, g, c.a().judged(), c.a().skill());
		if (!ans.yes()) {
			return Promising.no(c, ans, n.key(), request, holder);
		}
		int first = c.w().log.size();
		Map<String, Object> sold = InventoryService.trade(c.tx(), c.rules(), c.roller(), campaign(c), c.cid(), pc(c),
				"SELL", null, t.entry(), 1, Kernel.character(c, who),
				knows ? (long) t.worth() * Money.GP / KNOWN_STOLEN_SHARE : null,
				knows ? "knows it is not the band's to sell" : null);
		Map<String, Object> m = Kernel.since(c, first, "sold");
		m.put("paid", sold.get("price_received"));
		m.put("consent", ans.view(List.of()));
		return m;
	}

	/** A thing sold to {@code n}: given, for its price. */
	static Deeds.Deed sold(Kernel.Call c, Noun n, String id, String what) {
		return c.deed(Deeds.Kind.GIVE, n, id, 0, 0, World.NONE, 0, " sold " + what + " to " + n.name(c.w()) + ".");
	}

	/** Coin for silence about a deed of the band's: a gift with a promise not to tell. */
	static Map<String, Object> silence(Kernel.Call c, People.Who who) {
		World w = c.w();
		Deeds.check(c.a().what() != null && c.a().coin() != null && c.a().coin() > 0, "what",
				"Say about what (what: the deed's line) and for how much (coin).");
		Noun.Matter m = Work.known(c.tx(), c.cid(), c.a().what());
		if (m.event() == World.NONE || c.ledger().done.stream().noneMatch(d -> d.event() == m.event())) {
			return Kernel.nothing("silence is bought about the band's own deeds; it has none such as " + c.a().what());
		}
		Holder holder = Dealing.holder(w, who);
		Consent.Grounds g = Promising.grounds(c, holder);
		List<String> rules = Nature.rules(holder.temper(w));
		Promising.bearing(g, rules, Trait.GUARDED);
		if (rules.contains(Nature.rule(Trait.PLAIN))) {
			g.worsens().add(Nature.rule(Trait.PLAIN));
		}
		if (Kernel.purse(c.tx(), c.cid()) < c.a().coin()) {
			g.limits().add("the band holds " + Money.format(Kernel.purse(c.tx(), c.cid())));
		}
		Noun.Someone n = new Noun.Someone(who);
		String request = "silence " + m.event();
		Consent.Answer ans = Promising.urge(c, who, n.key(), request, g, c.a().judged(), c.a().skill());
		if (!ans.yes()) {
			return Promising.no(c, ans, n.key(), request, holder);
		}
		Kernel.credit(c.tx(), c.cid(), -c.a().coin(), n.name(w));
		Map<String, Object> out = Kernel.carry(c, "silence bought",
				c.deed(Deeds.Kind.GIVE, n, null, c.a().coin(), 0, World.NONE, 0,
						" gave " + Money.format(c.a().coin()) + " to " + n.name(w) + "."),
				Deeds.of(c.tx(), c.cid(), w, Deeds.Kind.PROMISE, n.key(), Things.BAND, Noun.EVENT + m.event(), 0, 0,
						World.NONE, 0, Promises.Term.SILENCE.word(), n.name(w) + " keeps silent about: " + m.line(),
						Deeds.Seen.NAMED));
		out.put("consent", ans.view(List.of()));
		return out;
	}

	static Holder holder(World w, People.Who who) {
		return who.local() != null ? Holder.of(who.local())
				: new Holder(null, who.person().id, People.where(w, who.person()));
	}

	/**
	 * take: what a site holds, or a thing from its holder, or coin from a treasury or a purse; from
	 * an owner it is a wrong, and they think the less of the band once they know.
	 */
	static Map<String, Object> take(Kernel.Call c) {
		Bridge.Act a = c.a();
		World w = c.w();
		Things.Thing t = a.what() == null ? null : thing(c, a.what());
		if (a.what() != null && t == null) {
			return Kernel.nothing("what is known is not taken but told: it passes by tell");
		}
		Deeds.check(a.to() != null || t != null, "to", "Say from whom or what (to), and what (what or coin).");
		Noun n = a.to() != null ? c.to()
				: t.holder().startsWith(Noun.SITE) ? new Noun.Site(Traces.site(w, Noun.id(t.holder())))
						: t.holder().equals(Things.BAND) ? null : Noun.of(c.tx(), c.cid(), w, t.holder());
		if (n == null) {
			return Kernel.nothing("the band holds " + t.what() + " already");
		}
		String away = Kernel.away(c, n);
		if (away != null) {
			return Kernel.nothing(away);
		}
		if (n instanceof Noun.Site s) {
			return Things.empty(c, s.place(), t);
		}
		if (n instanceof Noun.Den d) {
			return Kernel.nothing(d.name(w) + " stand between the band and what they hold: harm them first");
		}
		if (t != null) {
			if (!t.holder().equals(n.key())) {
				return Kernel.nothing(n.name(w) + " does not hold " + t.what() + ": it " + t.lies());
			}
			InventoryService.give(c.tx(), c.rules(), campaign(c), c.cid(), t.entry(), pc(c), 1, "taken");
			return Kernel.carry(c, "taken", took(c, n, t.id(), t.what()));
		}
		Deeds.check(a.coin() != null && a.coin() > 0, "coin", "Say what is taken: what (a thing) or coin (money).");
		return rob(c, n, a.coin());
	}

	/** A thing taken from {@code n}: a wrong to its realm, by its holder's nature. */
	static Deeds.Deed took(Kernel.Call c, Noun n, String id, String what) {
		Realm r = realm(c.w(), n);
		return c.deed(Deeds.Kind.TAKE, n, id, 0, 0, r == null ? World.NONE : r.id, wronged(c.w(), n, r),
				" took " + what + " from " + n.name(c.w()) + ".");
	}

	/** Coin from a realm's treasury, or from the purse of one the engine has made. */
	private static Map<String, Object> rob(Kernel.Call c, Noun n, long cp) {
		World w = c.w();
		Realm r = realm(w, n);
		if (r == null) {
			Binds.Bind b = n instanceof Noun.Someone ? Binds.of(c.tx(), c.cid(), n.key()) : null;
			Row ch = b == null ? null : c.tx().get("character", Ref.id(b.engineRef(), Ref.CHARACTER));
			if (ch == null || ch.lng("money_cp") < cp) {
				return n instanceof Noun.Someone ? Kernel.nothing(n.name(w) + " carries nothing like that sum")
						: Kernel.uncovered(c, Deeds.Kind.TAKE, n);
			}
			AccountService.transfer(c.tx(), c.cid(), b.engineRef(), pc(c), cp, "taken");
		} else if (r.treasury < cp / Money.GP) {
			return Kernel.nothing(n.name(w) + " has not so much to take");
		} else {
			Kernel.credit(c.tx(), c.cid(), cp, n.name(w));
		}
		return Kernel.carry(c, "taken", robbed(c, n, cp));
	}

	/** Coin taken from {@code n}: a wrong to its realm. */
	static Deeds.Deed robbed(Kernel.Call c, Noun n, long cp) {
		Realm r = realm(c.w(), n);
		return c.deed(Deeds.Kind.TAKE, n, null, cp, 0, r == null ? World.NONE : r.id, wronged(c.w(), n, r),
				" robbed " + (r == null ? n.name(c.w()) : r.name) + " of " + Money.format(cp) + ".");
	}

	/** How far a wrong to {@code n} lowers its realm's regard, by its holder's nature. */
	private static int wronged(World w, Noun n, Realm r) {
		return r == null ? 0 : Follow.wronged(n instanceof Noun.Someone s && s.who().local() != null
				? s.who().local().temper() : w.person(r.ruler).temper);
	}

	static String pc(Kernel.Call c) {
		return Ref.of(Ref.CHARACTER, Kernel.pc(c.tx(), c.cid()).id());
	}

	static Row campaign(Kernel.Call c) {
		return c.tx().get("campaign", c.cid());
	}
}
