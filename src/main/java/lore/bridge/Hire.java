package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Province;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.character.RuntimeService;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.economy.AccountService;
import se.hirt.mcp.rpg.economy.CashFlowService;
import se.hirt.mcp.rpg.economy.MoneyRef;
import se.hirt.mcp.rpg.ledger.LedgerService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.progression.PartyXp;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;
import se.hirt.mcp.rpg.session.Calendar;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * Hands for hire (code design people, section 1): what a hand wants, the bargain of hiring one, the
 * deed that makes them a member of the band with a daily wage, and their leaving when it goes
 * unpaid. The wage is the engine's cash flow, so the engine pays it and records what it could not.
 */
final class Hire {
	static final int WEEK = 7, MONTH = 30, LESSER = -2, LEFT = -2, STRANGERS = -2, TENTHS = 10, FIFTH = 5,
			CR_PER_LEVEL = 4, UNPAID_DAYS = 3, UNPAID_WRATHFUL = 2, UNPAID_PATIENT = 5;
	static final String DAILY = "{\"kind\":\"DAILY\",\"minute_of_day\":0}";

	private Hire() {
	}

	/** What is offered a hand: the wage a day in cp and the days paid in hand. */
	record Offer(Locals.Local hand, long wage, int days) {
		long due() {
			return wage * days;
		}

		String terms() {
			return days + (days == 1 ? " day's" : " days'") + " wage in hand (" + Money.format(due()) + ") at "
					+ Money.format(wage) + " a day";
		}
	}

	/** What bears on a hand's answer that does not move with the offer. */
	record Stand(Locals.Local hand, List<String> rules, boolean named, boolean abler, String last) {
		/** The reasons for an offer, each a small whole number with its words (section 1). */
		List<Bargain.Reason> reasons(World w, Offer o) {
			List<Bargain.Reason> out = new ArrayList<>(List.of(new Bargain.Reason(Hands.need(hand), "needs the work")));
			boolean wary = rules.contains(Nature.rule(Trait.SUSPICIOUS));
			out.add(named ? new Bargain.Reason(1, "knows the band by name") : new Bargain.Reason(wary ? STRANGERS : 0,
					wary ? Nature.rule(Trait.SUSPICIOUS) : "does not know the band"));
			long asked = Hands.asks(w, hand);
			int under = (int) Math.ceilDiv((asked - o.wage) * TENTHS, asked);
			if (under > 0) {
				out.add(new Bargain.Reason(-under,
						Money.format(o.wage) + " a day, under the " + Money.format(asked) + " asked"));
			} else if (o.wage * FIFTH >= asked * (FIFTH + 1)) {
				out.add(new Bargain.Reason(1, Money.format(o.wage) + " a day, a fifth over what is asked"));
			}
			boolean trusts = rules.contains(Nature.rule(Trait.TRUSTING));
			int ahead = o.days >= MONTH ? 2 : o.days >= WEEK || trusts ? 1 : 0;
			if (ahead > 0) {
				out.add(new Bargain.Reason(ahead, o.days >= WEEK
						? (ahead == 2 ? "a month's" : "a week's") + " wage in hand" : Nature.rule(Trait.TRUSTING)));
			}
			if (abler) {
				out.add(new Bargain.Reason(LESSER, "does not follow a lesser sword"));
			}
			if (last != null) {
				out.add(new Bargain.Reason(LEFT, last));
			}
			return out;
		}

		int sum(World w, Offer o) {
			return reasons(w, o).stream().mapToInt(Bargain.Reason::value).sum();
		}
	}

	/**
	 * propose {to, terms: hire, days, coin?} and hire {person, days, coin?}: the answer; with
	 * {@code hire} and a yes, the hand joins the band with the days paid and the wage as a daily
	 * cash flow, in this one call.
	 */
	static Map<String, Object> answer(Tx tx, long cid, World w, RulesData rules, Bridge.Act a, boolean hire) {
		int here = WorldSync.here(tx, cid);
		People.Who who = People.who(tx, cid, w, hire ? "person" : "to", hire ? a.person() : a.to(), null, null);
		Locals.Local hand = who.local();
		Deeds.check(hand != null && hand.role() == Locals.Role.SELLSWORD && hand.province() == here,
				hire ? "person" : "to", "Hire a hand where the band is. " + Bargain.here(w, here));
		Deeds.check(a.days() != null && a.days() > 0, "days", "days is the wage paid in hand: 1 or more.");
		Offer o = new Offer(hand, a.coin() == null ? Hands.asks(w, hand) : a.coin() * Money.GP, a.days());
		Row pc = pc(tx, cid);
		Stand g = new Stand(hand, Nature.rules(hand.temper()),
				!Name.of(Knowledge.of(tx, cid, here, World.NONE, null, false)).equals(Name.STRANGERS),
				challenge(rules, hand.block()) * CR_PER_LEVEL > level(tx, pc), last(tx, cid, w, here));
		int sum = g.sum(w, o);
		var m = new LinkedHashMap<String, Object>();
		m.put("to", hand.byname(w) + ", " + hand.office(w));
		m.put("terms", o.terms());
		m.put("answer", sum > 0 ? "yes" : "no");
		m.put("reasons", g.reasons(w, o).stream().map(Bargain.Reason::said).toList());
		m.put("sum", sum);
		m.put("turn", sum > 0 ? null : turn(w, g, o));
		m.values().removeIf(v -> v == null);
		if (hire && sum > 0) {
			m.putAll(join(tx, cid, w, rules, o, pc));
		}
		return m;
	}

	/** More days in hand, or a better wage, that would turn a no; else nothing. */
	private static String turn(World w, Stand g, Offer o) {
		for (int days = o.days + 1; days <= MONTH; days++) {
			if (g.sum(w, new Offer(o.hand, o.wage, days)) > 0) {
				return new Offer(o.hand, o.wage, days).terms() + " instead";
			}
		}
		Offer more = new Offer(o.hand, Hands.asks(w, o.hand) * (FIFTH + 1) / FIFTH, MONTH);
		return g.sum(w, more) > 0 ? more.terms() + " instead" : "nothing they would take from this band today";
	}

	/** The hand made a character, joined, paid the days in hand, and the wage a daily cash flow. */
	private static Map<String, Object> join(Tx tx, long cid, World w, RulesData rules, Offer o, Row pc) {
		Locals.Local h = o.hand;
		String ref = People.character(tx, cid, rules, Binds.Kind.LOCAL, h.worldRef(), h.block(), h.byname(w),
				h.office(w), h.age(), h.province());
		long id = Ref.id(ref, Ref.CHARACTER), now = GameTime.currentSeq(tx, cid);
		Deeds.check(
				tx.count("SELECT COUNT(*) FROM party_membership WHERE character_id = ? AND state IN "
						+ "('ACTIVE','SEPARATED','GUEST')", id) == 0,
				"person", h.name() + " is already with the band.");
		Deeds.check(pc.lng("money_cp") >= o.due(), "days",
				"The band holds " + Money.format(pc.lng("money_cp")) + "; " + o.terms() + " comes to more.");
		MoneyRef purse = new MoneyRef(MoneyRef.Kind.CHARACTER, pc.id()),
				theirs = new MoneyRef(MoneyRef.Kind.CHARACTER, id);
		purse.adjust(tx, cid, -o.due());
		theirs.adjust(tx, cid, o.due());
		AccountService.moneyFlowEvent(tx, cid, purse, theirs, o.due(),
				Money.format(o.due()) + " from " + pc.str("name") + " to " + h.name() + ": " + o.terms() + ".",
				"NOTABLE", null, null, null);
		long event = LedgerService.append(tx, cid,
				new LedgerService.EventSpec("PARTY_MEMBER_JOINED",
						h.name() + " joined the party: hired, " + o.terms() + ".", List.of(id), "MAJOR", "PARTY_KNOWN",
						"GM", null, null, null, Map.of("change", "JOIN")));
		tx.insert("party_membership", Map.of("campaign_id", cid, "character_id", id, "state", "ACTIVE", "joined_time",
				GameTime.render(now), "joined_seq", now, "cause_event_id", event, "notes", "hired"));
		Row live = tx.get("character", id);
		long xp = PartyXp.joiningXp(tx, tx.get("campaign", cid));
		if (xp > live.lng("xp")) {
			RuntimeService.grantXp(tx, rules, live, xp - live.lng("xp"));
		}
		long start = now + (long) o.days * GameTime.MINUTES_PER_DAY;
		Map<String, Object> schedule = Json.readMap(DAILY);
		String name = "Wage of " + h.name() + " (" + ref + ")";
		var flow = new LinkedHashMap<String, Object>(
				Map.of("campaign_id", cid, "name", name, "kind", "MONEY", "from_ref", purse.toString(), "to_ref",
						theirs.toString(), "amount_json", Json.write(Map.of("fixed_cp", o.wage)), "schedule_json",
						DAILY, "start_seq", start, "active", 1L, "revision", 0L));
		flow.put("next_due_seq", CashFlowService.nextDue(schedule, Calendar.forCampaign(tx, cid), now, start, null));
		long f = tx.insert(AccountService.CASH_FLOW, flow);
		long defined = LedgerService.append(tx, cid, new LedgerService.EventSpec("CASH_FLOW_DEFINED",
				"Cash flow defined: " + name + ", " + Money.format(o.wage) + " a day.", null, "MINOR", "PARTY_KNOWN",
				"GM", null, null, null, Map.of("cash_flow", Ref.of(AccountService.CASH_FLOW, f))));
		tx.update(AccountService.CASH_FLOW, f, Map.of("created_event_id", defined));
		var m = new LinkedHashMap<String, Object>();
		m.put("character", ref);
		m.put("paid", Money.format(o.due()) + " in hand, from " + pc.str("name"));
		m.put("wage",
				Money.format(o.wage) + " a day from " + pc.str("name") + ", from "
						+ Calendar.forCampaign(tx, cid).dateOf(start).get("display") + " ("
						+ Ref.of(AccountService.CASH_FLOW, f) + ")");
		m.put("party",
				tx.query("SELECT c.name FROM party_membership m JOIN character c ON c.id = m.character_id "
						+ "WHERE m.campaign_id = ? AND m.state = 'ACTIVE' ORDER BY m.id", cid).stream()
						.map(r -> r.str("name")).toList());
		return m;
	}

	/**
	 * After the clock moves: a hand whose wage went unpaid three days running (two if they do not
	 * forgive, five if they let a slight pass) leaves the band for their town. Returns a line each.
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
			long now = GameTime.currentSeq(tx, cid), town = WorldSync.end(WorldSync.bound(tx, cid), g.hand.province());
			String line = g.hand.byname(w) + " left the band with " + limit + " days' wage unpaid, and went back to "
					+ w.provinces[g.hand.province()].name + ": the band owes " + Money.format(g.unpaid(tx)) + ".";
			long event = LedgerService.append(tx, cid, new LedgerService.EventSpec("PARTY_MEMBER_LEFT", line,
					List.of(g.character), "MAJOR", "PARTY_KNOWN", "GM", null, town, null, Map.of("change", "LEAVE")));
			tx.update("party_membership", g.membership, Map.of("state", "LEFT", "left_time", GameTime.render(now),
					"left_seq", now, "cause_event_id", event));
			tx.update("character", g.character, Map.of("location_id", town));
			tx.update(AccountService.CASH_FLOW, g.flow, Map.of("active", 0L));
			out.add(line);
		}
		return out;
	}

	/** What a hand who left unpaid wants of the band: the wage owed, known in their town. */
	static List<Wants.Want> owed(Tx tx, long cid, World w) {
		return hands(tx, cid, w).stream().filter(g -> g.state.equals("LEFT") && g.unpaid(tx) > 0)
				.map(g -> new Wants.Want(
						new Leads.Id(Wants.Kind.GAIN, g.hand.province(), "claim-h" + g.hand.index()).toString(),
						Wants.Kind.GAIN, Wants.End.CLAIM, Wants.Holder.of(g.hand), Hands.NEED, g.hand.name(),
						"The band left " + g.hand.name() + "'s wage unpaid: " + Money.format(g.unpaid(tx)) + " owed.",
						g.hand.province(), (int) (g.unpaid(tx) / Money.GP), null, null, "it is remembered", List.of()))
				.toList();
	}

	/**
	 * A hand the band hired: who, their character, last membership and its state, and their wage.
	 */
	private record Gone(Locals.Local hand, long character, long membership, String state, long flow) {
		long unpaid(Tx tx) {
			return tx.count("SELECT COALESCE(SUM(amount_cp), 0) FROM cash_flow_run WHERE cash_flow_id = ? AND status = "
					+ "'UNPAID'", flow);
		}
	}

	/**
	 * The hands the band hired, the latest first; a hand whose town's term moved on is no longer
	 * one.
	 */
	private static List<Gone> hands(Tx tx, long cid, World w) {
		List<Gone> out = new ArrayList<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.LOCAL)) {
			Province p = w.provinces[Integer.parseInt(b.worldRef().split(":")[1].substring(1))];
			long id = Ref.id(b.engineRef(), Ref.CHARACTER);
			Locals.hands(w, p).stream().filter(h -> h.worldRef().equals(b.worldRef())).findFirst()
					.ifPresent(h -> tx.queryOne("SELECT m.id, m.state, f.id AS flow FROM party_membership m JOIN "
							+ "cash_flow f ON f.to_ref = ? WHERE m.character_id = ? ORDER BY m.id DESC, f.id DESC LIMIT 1",
							Ref.of(Ref.CHARACTER, id), id)
							.ifPresent(r -> out.add(new Gone(h, id, r.id(), r.str("state"), r.lng("flow")))));
		}
		return out.reversed();
	}

	/** The band's last hand died or left unpaid, as known in their town, which is here. */
	private static String last(Tx tx, long cid, World w, int here) {
		Gone g = hands(tx, cid, w).stream().findFirst().orElse(null);
		boolean dead = g != null && "DEAD".equals(tx.get("character", g.character).str("life_state"));
		return g == null || g.hand.province() != here || !dead && !(g.state.equals("LEFT") && g.unpaid(tx) > 0) ? null
				: "the band's last hand, " + g.hand.name() + (dead ? ", died with it" : ", left it unpaid");
	}

	/** A stat block's challenge rating. */
	private static double challenge(RulesData rules, String block) {
		String cr = String.valueOf(rules.find(block).orElseThrow().payload().get("cr"));
		String[] part = cr.split("/");
		return part.length == 1 ? Double.parseDouble(cr) : Double.parseDouble(part[0]) / Double.parseDouble(part[1]);
	}

	private static int level(Tx tx, Row pc) {
		return (int) tx.count("SELECT COALESCE(SUM(level), 0) FROM character_class WHERE character_id = ?", pc.id());
	}

	private static Row pc(Tx tx, long cid) {
		return tx.queryOne("SELECT c.* FROM character c JOIN player_control_assignment a ON a.character_id = c.id "
				+ "WHERE a.campaign_id = ? AND a.active = 1 ORDER BY a.id LIMIT 1", cid).orElseThrow();
	}
}
