package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.economy.AccountService;
import se.hirt.mcp.rpg.economy.CashFlowService;
import se.hirt.mcp.rpg.party.PartyService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;
import se.hirt.mcp.rpg.session.Calendar;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * Hands for hire (code design people, section 1): a promise of a wage, put to the hand by the
 * Influence rule; the engine makes them a member with the days paid in hand and the wage a daily
 * cash flow, by its own code. Unpaid past their patience, they leave and are owed (kernel A3 row
 * 7).
 */
final class Hire {
	static final int WEEK = 7, CR_PER_LEVEL = 4, UNPAID_DAYS = 3, UNPAID_WRATHFUL = 2, UNPAID_PATIENT = 5;

	private Hire() {
	}

	/**
	 * promise to a hand: {@code days} of wage in hand at {@code coin} gp a day or what they ask.
	 */
	static Map<String, Object> hire(Kernel.Call c, People.Who who) {
		World w = c.w();
		Locals.Local hand = who.local();
		if (hand == null || hand.role() != Locals.Role.SELLSWORD) {
			return Kernel.nothing(new Noun.Someone(who).name(w) + " is not for hire");
		}
		String gone = gone(c.tx(), c.cid()).get(hand.worldRef());
		if (gone != null) {
			return Kernel.nothing(hand.name() + " " + gone);
		}
		Deeds.check(c.a().days() != null && c.a().days() > 0, "days", "days is the wage paid in hand: 1 or more.");
		long wage = c.a().coin() == null ? Hands.asks(w, hand) : c.a().coin();
		int days = c.a().days();
		Holder holder = Holder.of(hand);
		Row pc = Kernel.pc(c.tx(), c.cid());
		Consent.Grounds g = grounds(Promising.grounds(c, holder), w, hand, wage, days,
				challenge(c, hand.block()) * CR_PER_LEVEL > level(c.tx(), pc), last(c.tx(), c.cid(), w, c.here()),
				pc.lng("money_cp"));
		Consent.Answer ans = Promising.urge(c, who, hand.worldRef(), "hire", g, c.a().judged(), c.a().skill());
		if (!ans.yes()) {
			return Promising.no(c, ans, hand.worldRef(), "hire", holder);
		}
		Map<String, Object> joined = join(c, hand, wage, days, pc);
		Map<String, Object> m = Kernel.carry(c, hand.byname(w) + " joined the band");
		m.putAll(joined);
		m.put("consent", ans.view(List.of()));
		return m;
	}

	/**
	 * What a hand's answer rests on (people, section 1): the wage against what they ask, coin in
	 * hand from strangers, an abler sword, the band's last hand; the purse a limit.
	 */
	static Consent.Grounds grounds(
		Consent.Grounds g, World w, Locals.Local hand, long wage, int days, boolean abler, String last, long purse) {
		long asked = Hands.asks(w, hand);
		List<String> rules = Nature.rules(hand.temper());
		if (wage >= asked) {
			g.serves().add("a wage of " + Money.format(wage) + " a day, with " + days + " days in hand");
		} else {
			g.worsens().add(Money.format(wage) + " a day, under the " + Money.format(asked) + " asked");
		}
		if (days >= WEEK || rules.contains(Nature.rule(Trait.TRUSTING))) {
			// Coin in hand, or a trusting nature, turns "does not deal with strangers" (people, section 1).
			g.worsens().removeIf(x -> x.startsWith(Nature.rule(Trait.SUSPICIOUS)));
		}
		if (abler) {
			g.worsens().add("does not follow a lesser sword");
		}
		if (last != null) {
			g.worsens().add(last);
		}
		if (purse < wage * days) {
			g.limits().add("the band holds " + Money.format(purse) + "; " + days + " days come to more");
		}
		return g;
	}

	/**
	 * The character made, the wage a daily cash flow (the hire that stands: Moves.joined), joined,
	 * and paid the days in hand.
	 */
	private static Map<String, Object> join(Kernel.Call c, Locals.Local h, long wage, int days, Row pc) {
		Tx tx = c.tx();
		long cid = c.cid();
		World w = c.w();
		String ref = People.character(tx, cid, c.rules(), Binds.Kind.LOCAL, h.worldRef(), h.block(), h.byname(w),
				h.office(w), h.age(), h.province());
		String purse = Ref.of(Ref.CHARACTER, pc.id());
		Row campaign = tx.get("campaign", cid);
		long start = GameTime.currentSeq(tx, cid) + (long) days * GameTime.MINUTES_PER_DAY;
		Calendar cal = Calendar.forCampaign(tx, cid);
		Map<String, Object> on = new LinkedHashMap<>(cal.dateOf(start));
		on.put("minute_of_day", (int) (start % GameTime.MINUTES_PER_DAY));
		Map<String, Object> flow = CashFlowService.define(tx, campaign, cid,
				Map.of("name", "Wage of " + h.name() + " (" + ref + ")", "kind", "MONEY", "from", purse, "to", ref,
						"amount", wage, "schedule", Map.of("kind", "DAILY", "minute_of_day", 0), "start", on));
		PartyService.membership(tx, c.rules(), campaign, cid, ref, "JOIN", "hired");
		// The town's place is empty, and held anew a season later (Hands.filled).
		WorldStore.act(tx, cid, Deeds.of(tx, cid, w, Deeds.Kind.PROMISE, null, h.worldRef(), "hire", wage, days,
				World.NONE, 0, Promises.Term.HIRE.word(), " hired " + h.name() + ".", Deeds.Seen.NAMED));
		AccountService.transfer(tx, cid, purse, ref, wage * days, days + " days' wage in hand");
		var m = new LinkedHashMap<String, Object>();
		m.put("character", ref);
		m.put("wage",
				Money.format(wage) + " a day from " + cal.dateOf(start).get("display") + " (" + flow.get("ref") + ")");
		return m;
	}

	/**
	 * After the clock moves: a hand whose wage went unpaid three days running (two if they do not
	 * forgive, five if they let a slight pass) leaves the band for their town. A line each.
	 */
	static List<String> leave(Tx tx, long cid, World w) {
		List<String> out = new ArrayList<>();
		for (Gone g : hands(tx, cid, w)) {
			List<String> rules = Nature.rules(g.hand.temper());
			int limit = rules.contains(Nature.rule(Trait.WRATHFUL)) ? UNPAID_WRATHFUL
					: rules.contains(Nature.rule(Trait.PATIENT)) ? UNPAID_PATIENT : UNPAID_DAYS;
			List<String> last = tx
					.query("SELECT status FROM cash_flow_run WHERE cash_flow_id = ? ORDER BY id DESC LIMIT ?", g.flow,
							limit)
					.stream().map(r -> r.str("status")).toList();
			if (!g.state.equals("ACTIVE") || last.size() < limit || last.stream().anyMatch(s -> !s.equals("UNPAID"))) {
				continue;
			}
			String line = g.hand.byname(w) + " left the band with " + limit + " days' wage unpaid, and went back to "
					+ w.provinces[g.hand.province()].name + ": the band owes " + Money.format(g.unpaid(tx, cid, w))
					+ ".";
			PartyService.membership(tx, null, tx.get("campaign", cid), cid, Ref.of(Ref.CHARACTER, g.character), "LEAVE",
					line);
			tx.update("character", g.character,
					Map.of("location_id", WorldSync.end(WorldSync.bound(tx, cid), g.hand.province())));
			tx.update(AccountService.CASH_FLOW, g.flow, Map.of("active", 0L));
			out.add(line);
		}
		return out;
	}

	/** What a hand who left unpaid wants of the band: the wage owed less what was given since. */
	static List<Wants.Want> owed(Tx tx, long cid, World w) {
		return hands(tx, cid, w).stream().filter(g -> g.state.equals("LEFT") && g.unpaid(tx, cid, w) > 0)
				.map(g -> new Wants.Want(
						new Leads.Id(Wants.Kind.GAIN, g.hand.province(), "claim-h" + g.hand.index()).toString(),
						Wants.Kind.GAIN, Wants.End.CLAIM, Holder.of(g.hand), Hands.NEED, g.hand.name(),
						"The band left " + g.hand.name() + "'s wage unpaid: " + Money.format(g.unpaid(tx, cid, w))
								+ " owed.",
						g.hand.province(), (int) (g.unpaid(tx, cid, w) / Money.GP), null, null, "it is remembered",
						List.of()))
				.toList();
	}

	/**
	 * A hand the band hired: who, their character, last membership and its state, and their wage.
	 */
	private record Gone(Locals.Local hand, long character, long membership, String state, long flow) {
		/** The wage that went unpaid, less coin given them since. */
		long unpaid(Tx tx, long cid, World w) {
			long runs = tx.count("SELECT COALESCE(SUM(amount_cp), 0) FROM cash_flow_run WHERE cash_flow_id = ? AND "
					+ "status = 'UNPAID'", flow);
			long given = WorldStore.ledger(tx, cid).done.stream().map(Ledger.Done::deed).filter(
					d -> d.kind() == Deeds.Kind.GIVE && d.band() && hand.worldRef().equals(d.to()) && d.what() == null)
					.mapToLong(Deeds.Deed::coin).sum();
			return Math.max(0, runs - given);
		}
	}

	/**
	 * The hands the band hired, the latest first; a hand whose place no longer is is no longer one.
	 */
	private static List<Gone> hands(Tx tx, long cid, World w) {
		List<Gone> out = new ArrayList<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.LOCAL)) {
			long id = Ref.id(b.engineRef(), Ref.CHARACTER);
			Hands.find(w, b.worldRef()).filter(h -> h.role() == Locals.Role.SELLSWORD)
					.ifPresent(h -> tx.queryOne("SELECT m.id, m.state, f.id AS flow FROM party_membership m JOIN "
							+ "cash_flow f ON f.to_ref = ? WHERE m.character_id = ? ORDER BY m.id DESC, f.id DESC LIMIT 1",
							Ref.of(Ref.CHARACTER, id), id)
							.ifPresent(r -> out.add(new Gone(h, id, r.id(), r.str("state"), r.lng("flow")))));
		}
		return out.reversed();
	}

	/**
	 * Whether the hire of the hand bound to the engine character stands: the wage its hire made
	 * runs.
	 */
	static boolean stands(Tx tx, long cid, World w, long character) {
		return hands(tx, cid, w).stream()
				.anyMatch(g -> g.character == character && tx.get(AccountService.CASH_FLOW, g.flow).bool("active"));
	}

	/**
	 * The hands who are not for hire, by key, and why (the long-campaign fixes): with the band,
	 * dead, or gone from it.
	 */
	static Map<String, String> gone(Tx tx, long cid) {
		Map<String, String> out = new java.util.TreeMap<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.LOCAL)) {
			long id = Ref.id(b.engineRef(), Ref.CHARACTER);
			String state = tx
					.queryOne("SELECT state FROM party_membership WHERE character_id = ? ORDER BY id DESC LIMIT 1", id)
					.map(r -> r.str("state")).orElse(null);
			String why = "DEAD".equals(tx.get("character", id).str("life_state")) ? "is dead" : state == null ? null
					: Set.of("ACTIVE", "SEPARATED", "GUEST").contains(state) ? "is with the band" : "left the band";
			if (why != null) {
				out.put(b.worldRef(), why);
			}
		}
		return out;
	}

	/** The band's last hand died or left unpaid, as known in their town, which is here. */
	private static String last(Tx tx, long cid, World w, int here) {
		Gone g = hands(tx, cid, w).stream().findFirst().orElse(null);
		boolean dead = g != null && "DEAD".equals(tx.get("character", g.character).str("life_state"));
		return g == null || g.hand.province() != here || !dead && !(g.state.equals("LEFT") && g.unpaid(tx, cid, w) > 0)
				? null : "the band's last hand, " + g.hand.name() + (dead ? ", died with it" : ", left it unpaid");
	}

	/** A stat block's challenge rating. */
	private static double challenge(Kernel.Call c, String block) {
		String cr = String.valueOf(c.rules().find(block).orElseThrow().payload().get("cr"));
		String[] part = cr.split("/");
		return part.length == 1 ? Double.parseDouble(cr) : Double.parseDouble(part[0]) / Double.parseDouble(part[1]);
	}

	private static int level(Tx tx, Row pc) {
		return (int) tx.count("SELECT COALESCE(SUM(level), 0) FROM character_class WHERE character_id = ?", pc.id());
	}

	/** A local's place is held anew a season after their death (Hands.filled). */
	static void died(Tx tx, long cid, World w, Binds.Bind b, String cause) {
		if (b != null && b.kind() == Binds.Kind.LOCAL && !w.vacated.containsKey(b.worldRef())) {
			WorldStore.act(tx, cid,
					Deeds.of(tx, cid, w, Deeds.Kind.HARM, Deeds.FATE, b.worldRef(), null, 0, 0, World.NONE, 0, cause,
							tx.get("character", Ref.id(b.engineRef(), Ref.CHARACTER)).str("name") + " died.",
							Deeds.Seen.NAMED));
		}
	}
}
