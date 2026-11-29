package lore.bridge;

import java.util.List;
import java.util.Map;
import lore.ground.Place;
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
 * its transfers; a sale is the engine's trade.
 */
final class Dealing {
	static final int COIN_PER_STANDING = 100, BROUGHT_STANDING = 10, KNOWN_STOLEN_SHARE = 2;

	private Dealing() {
	}

	static Map<String, Object> give(Kernel.Call c) {
		Bridge.Act a = c.a();
		Deeds.check(a.what() != null || a.coin() != null && a.coin() > 0, "what",
				"Say what is given: what (a thing's id or name) or coin (gp).");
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
		return who == null ? Kernel.uncovered(c, Deeds.Kind.GIVE, n) : thing(c, who, t);
	}

	/**
	 * Coin to a realm's treasury, or into the hands of one the engine has made; else it leaves the
	 * band.
	 */
	private static Map<String, Object> coin(Kernel.Call c, Noun n, int gp) {
		if (Kernel.purse(c.tx(), c.cid()) < gp) {
			return Kernel.nothing("the band holds " + Kernel.purse(c.tx(), c.cid()) + " gp");
		}
		Realm r = realm(c.w(), n);
		Binds.Bind b = r == null && n instanceof Noun.Someone ? Binds.of(c.tx(), c.cid(), n.key()) : null;
		if (b != null) {
			AccountService.transfer(c.tx(), c.cid(), pc(c), b.engineRef(), (long) gp * Money.GP, "given");
		} else {
			Kernel.credit(c.tx(), c.cid(), -gp, n.name(c.w()));
		}
		return Kernel.carry(c, "given", c.deed(Deeds.Kind.GIVE, n, null, gp, 0, r == null ? World.NONE : r.id,
				r == null ? 0 : gp / COIN_PER_STANDING, " gave " + gp + " gp to " + n.name(c.w()) + "."));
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

	/** A thing by id or name; null for what is not a thing. */
	private static Things.Thing thing(Kernel.Call c, String ref) {
		return Things.of(c.tx(), c.cid(), c.w()).stream()
				.filter(t -> t.id().equalsIgnoreCase(ref) || Refs.match(t.what(), ref) > 0).findFirst().orElse(null);
	}

	/**
	 * A thing to a person, by the engine's own transfer: to one who wants it back, brought home
	 * (they give what their want gives); to one who buys such things or for a price asked, sold by
	 * the engine's trade; else a gift.
	 */
	private static Map<String, Object> thing(Kernel.Call c, People.Who who, Things.Thing t) {
		World w = c.w();
		Noun.Someone n = new Noun.Someone(who);
		Holder holder = holder(w, who);
		Wants.Want wanted = Wants.of(Knowledge.party(c.tx(), c.cid()), c.here(), List.of(t)).stream()
				.filter(x -> x.end() == Wants.End.BRING && x.holder().equals(holder) && x.about().equals(t.what()))
				.findFirst().orElse(null);
		boolean buys = who.local() != null && who.local().role().name().equalsIgnoreCase(t.buyer());
		if (wanted == null && (buys || c.a().coin() != null)) {
			return sale(c, who, holder, t, buys);
		}
		InventoryService.give(c.tx(), c.rules(), campaign(c), c.cid(), t.entry(), Kernel.character(c, who), 1, "given");
		Realm payer = wanted == null ? null : wanted.payer();
		Deeds.Deed gift = c.deed(Deeds.Kind.GIVE, n, t.id(), 0, 0, payer == null ? World.NONE : payer.id,
				wanted == null ? 0 : BROUGHT_STANDING,
				(wanted == null ? " gave " : " brought ") + t.what() + " to " + n.name(w) + ".");
		return wanted == null ? Kernel.carry(c, "given", gift) : Kernel.carry(c, "brought home", gift, Follow.gives(c,
				holder.key(w), wanted.gp(), payer, payer == null ? wanted.from() : payer.name, t.what()));
	}

	/**
	 * A sale (code design kernel, A0): whether they deal is the Influence rule; what it fetches is
	 * the engine's trade at the SRD's price for a treasure, and half from one who knows it is
	 * stolen.
	 */
	private static Map<String, Object> sale(
		Kernel.Call c, People.Who who, Holder holder, Things.Thing t, boolean buys) {
		Noun.Someone n = new Noun.Someone(who);
		boolean knows = Things.known(c.tx(), c.cid(), c.here(), n.key(), t);
		Consent.Grounds g = Promising.grounds(c, holder);
		if (buys) {
			g.serves().add("buys such things" + (knows ? ", knowing it is not the band's: for half" : ""));
		} else {
			g.worsens().add("does not buy such things: the " + t.buyer() + " does");
		}
		String request = "sell " + t.id();
		Consent.Answer ans = Promising.urge(c, who, n.key(), request, g);
		if (!ans.yes()) {
			return Promising.no(c, ans, n.key(), request, holder);
		}
		Map<String, Object> sold = InventoryService.trade(c.tx(), c.rules(), campaign(c), c.cid(), pc(c), "SELL", null,
				t.entry(), 1, Kernel.character(c, who), knows ? (long) t.worth() * Money.GP / KNOWN_STOLEN_SHARE : null,
				knows ? "knows it is not the band's to sell" : null);
		Map<String, Object> m = Kernel.carry(c, "sold", c.deed(Deeds.Kind.GIVE, n, t.id(), 0, 0, World.NONE, 0,
				" sold " + t.what() + " to " + n.name(c.w()) + "."));
		m.put("paid", sold.get("price_received"));
		m.put("consent", ans.view(List.of()));
		return m;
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
			g.limits().add("the band holds " + Kernel.purse(c.tx(), c.cid()) + " gp");
		}
		Noun.Someone n = new Noun.Someone(who);
		String request = "silence " + m.event();
		Consent.Answer ans = Promising.urge(c, who, n.key(), request, g);
		if (!ans.yes()) {
			return Promising.no(c, ans, n.key(), request, holder);
		}
		Kernel.credit(c.tx(), c.cid(), -c.a().coin(), n.name(w));
		Map<String, Object> out = Kernel.carry(c, "silence bought",
				c.deed(Deeds.Kind.GIVE, n, null, c.a().coin(), 0, World.NONE, 0,
						" gave " + c.a().coin() + " gp to " + n.name(w) + "."),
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
		if ("lost".equalsIgnoreCase(a.roll())) {
			return Kernel.failed(c, Deeds.Kind.TAKE, n);
		}
		if (n instanceof Noun.Site s) {
			return site(c, s.place(), t);
		}
		if (n instanceof Noun.Den d) {
			return Kernel.nothing(d.name(w) + " stand between the band and what they hold: harm them first");
		}
		if (t != null) {
			if (!t.holder().equals(n.key())) {
				return Kernel.nothing(n.name(w) + " does not hold " + t.what() + ": it " + t.lies());
			}
			Realm r = realm(w, n);
			InventoryService.give(c.tx(), c.rules(), campaign(c), c.cid(), t.entry(), pc(c), 1, "taken");
			return Kernel.carry(c, "taken", c.deed(Deeds.Kind.TAKE, n, t.id(), 0, 0, r == null ? World.NONE : r.id,
					wronged(w, n, r), " took " + t.what() + " from " + n.name(w) + "."));
		}
		Deeds.check(a.coin() != null && a.coin() > 0, "coin", "Say what is taken: what (a thing) or coin (gp).");
		return rob(c, n, a.coin());
	}

	/** Coin from a realm's treasury, or from the purse of one the engine has made. */
	private static Map<String, Object> rob(Kernel.Call c, Noun n, int gp) {
		World w = c.w();
		Realm r = realm(w, n);
		if (r == null) {
			Binds.Bind b = n instanceof Noun.Someone ? Binds.of(c.tx(), c.cid(), n.key()) : null;
			Row ch = b == null ? null : c.tx().get("character", Ref.id(b.engineRef(), Ref.CHARACTER));
			if (ch == null || ch.lng("money_cp") < (long) gp * Money.GP) {
				return n instanceof Noun.Someone ? Kernel.nothing(n.name(w) + " carries nothing like that sum")
						: Kernel.uncovered(c, Deeds.Kind.TAKE, n);
			}
			AccountService.transfer(c.tx(), c.cid(), b.engineRef(), pc(c), (long) gp * Money.GP, "taken");
		} else if (r.treasury < gp) {
			return Kernel.nothing(n.name(w) + " has not so much to take");
		} else {
			Kernel.credit(c.tx(), c.cid(), gp, n.name(w));
		}
		return Kernel.carry(c, "taken", c.deed(Deeds.Kind.TAKE, n, null, gp, 0, r == null ? World.NONE : r.id,
				wronged(w, n, r), " robbed " + (r == null ? n.name(w) : r.name) + " of " + gp + " gp."));
	}

	/**
	 * What a site holds, or one thing of it: each becomes an engine item and the coin loot found;
	 * unowned it is anyone's, owned it is a wrong to its owner.
	 */
	private static Map<String, Object> site(Kernel.Call c, Place site, Things.Thing t) {
		World w = c.w();
		if (Things.emptied(c.ledger(), site)) {
			return Kernel.nothing("nothing is left in the " + site.name() + ": the band emptied it");
		}
		Holds holds = Holds.of(w, site, false);
		int coin = t == null ? holds.coin() : 0;
		List<Things.Thing> taken = Things.inSite(w, site).stream().filter(x -> t == null || x.id().equals(t.id()))
				.toList();
		Things.Thing owned = taken.stream().filter(x -> x.owner().startsWith(Noun.PERSON)).findFirst().orElse(null);
		Realm r = owned == null ? null : People.serving(w, w.person(Noun.id(owned.owner())));
		Map<String, Object> m = Kernel.carry(c, t == null ? "emptied" : "taken",
				c.deed(Deeds.Kind.TAKE, new Noun.Site(site), t == null ? null : t.id(), coin, 0,
						r == null ? World.NONE : r.id, r == null ? 0 : Follow.wronged(w.person(r.ruler).temper),
						t == null
								? " emptied the " + site.name()
										+ (c.a().how() == null ? "." : " (" + c.a().how() + ").")
								: " took " + t.what() + " from the " + site.name() + "."));
		taken.forEach(x -> Things.found(c, x, pc(c)));
		if (coin > 0) {
			InventoryService.grant(c.tx(), c.rules(), campaign(c), c.cid(), pc(c), List.of(), (long) coin * Money.GP,
					"WORLD", "found in the " + site.name());
		}
		m.put("found", t == null ? holds.view() : Map.of("things", List.of(t.what())));
		return m;
	}

	/** How far a wrong to {@code n} lowers its realm's regard, by its holder's nature. */
	private static int wronged(World w, Noun n, Realm r) {
		return r == null ? 0 : Follow.wronged(n instanceof Noun.Someone s && s.who().local() != null
				? s.who().local().temper() : w.person(r.ruler).temper);
	}

	private static String pc(Kernel.Call c) {
		return Ref.of(Ref.CHARACTER, Kernel.pc(c.tx(), c.cid()).id());
	}

	private static Row campaign(Kernel.Call c) {
		return c.tx().get("campaign", c.cid());
	}
}
