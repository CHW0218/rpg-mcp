package lore.bridge;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.economy.AccountService;
import se.hirt.mcp.rpg.economy.CashFlowService;
import se.hirt.mcp.rpg.narrative.NarrativeService;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.session.Calendar;
import se.hirt.mcp.rpg.session.GameTime;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;

/**
 * promise (code design kernel, A2): terms offered to someone, kept, or broken. Work for a want,
 * with an advance, a rate or a retainer; leave or service; a hand's wage; silence bought with coin.
 * Each is put to the one it binds by the Influence rule (Consent).
 */
final class Promising {
	static final int MAX_SHARE = 50, ROOM = 4, PERCENT = 100;
	static final String URGED = "urged" + Promises.REFUSED;

	private Promising() {
	}

	static Map<String, Object> promise(Kernel.Call c) {
		World w = c.w();
		Noun n = c.to();
		People.Who who = switch (n) {
		case Noun.Someone s -> s.who();
		case Noun.Group g -> new People.Who(null, w.person(g.realm().ruler));
		case Noun.Town t when !w.provinces[t.province()].wild() ->
			new People.Who(Locals.of(w, t.province(), "reeve"), null);
		default -> null;
		};
		if (who == null) {
			return Kernel.nothing(n.name(w) + " has no voice to answer a promise: deal with one who has");
		}
		Promises.Term term = c.a().terms() == null
				? who.local() != null && who.local().role() == Locals.Role.SELLSWORD ? Promises.Term.HIRE
						: Promises.Term.WORK
				: Arrays.stream(Promises.Term.values()).filter(t -> t.word().equalsIgnoreCase(c.a().terms()))
						.findFirst()
						.orElseThrow(() -> Refs.refused("terms",
								"work, advance, rate, retainer, service, leave, hire, silence, peace or break",
								c.a().terms(),
								Arrays.stream(Promises.Term.values()).map(Promises.Term::word).toList()));
		String away = term == Promises.Term.BREAK ? null : Kernel.away(c, new Noun.Someone(who));
		if (away != null) {
			return Kernel.nothing(away);
		}
		return switch (term) {
		case HIRE -> Hire.hire(c, who);
		case SILENCE -> Dealing.silence(c, who);
		case PEACE -> Work.peace(c, who);
		case BREAK -> broken(c, who);
		default -> work(c, who, term);
		};
	}

	/** What a holder's answer rests on, as far as it does not move with the request. */
	static Consent.Grounds grounds(Kernel.Call c, Holder holder) {
		World w = c.w();
		Realm r = holder.realm(w);
		int regard = r == null ? 0 : Knowledge.regard(Knowledge.learned(c.tx(), c.cid())).getOrDefault(r.id, 0);
		boolean named = !Name.of(Knowledge.of(c.tx(), c.cid(), c.here(), World.NONE, null, false))
				.equals(Name.STRANGERS);
		Consent.Grounds g = Consent.Grounds.of(Consent.Attitude.of(regard, named));
		if (!named && Nature.rules(holder.temper(w)).contains(Nature.rule(Trait.SUSPICIOUS))) {
			g.worsens().add(Nature.rule(Trait.SUSPICIOUS) + ", and the band is strangers here");
		}
		return g;
	}

	/**
	 * The Influence rule on {@code who} for {@code request}, as {@code judged} (null: only the
	 * grounds), urged with {@code skill}; a failed urging bars it for a day.
	 */
	static Consent.Answer urge(
		Kernel.Call c, People.Who who, String key, String request, Consent.Grounds g, String judged, String skill) {
		long now = se.hirt.mcp.rpg.session.GameTime.currentSeq(c.tx(), c.cid());
		String barred = c.ledger().done.stream().map(Ledger.Done::deed)
				.filter(d -> URGED.equals(d.how()) && key.equals(d.to()) && request.equals(d.what())
						&& WorldStore.minute(d.month(), d.day() + 1) > now)
				.map(d -> (String) se.hirt.mcp.rpg.session.Calendar.forCampaign(c.tx(), c.cid())
						.dateOf(WorldStore.minute(d.month(), d.day() + 1)).get("display"))
				.findFirst().orElse(null);
		long tomorrow = (now / WorldStore.MINUTES_PER_DAY + 1) * WorldStore.MINUTES_PER_DAY;
		return Consent.urge(c.tx(), c.cid(), c.rules(), c.roller(), g, judged, skill, Kernel.intelligence(c, who),
				barred,
				(String) se.hirt.mcp.rpg.session.Calendar.forCampaign(c.tx(), c.cid()).dateOf(tomorrow).get("display"));
	}

	/** A no, or only the grounds: what they would be willing for; a failed check is remembered. */
	static Map<String, Object> no(Kernel.Call c, Consent.Answer ans, String key, String request, Holder holder) {
		if (ans.check() != null) {
			WorldStore.act(c.tx(), c.cid(), Deeds.of(c.tx(), c.cid(), c.w(), Deeds.Kind.PROMISE, null, key, request, 0,
					0, World.NONE, 0, URGED, request, Deeds.Seen.NAMED));
		}
		var m = new LinkedHashMap<String, Object>(Map.of("did", ans.judged() == null
				? "nothing yet: say how they take it (judged: willing, hesitant or unwilling)" : Kernel.NOTHING));
		m.put("consent", ans.view(Wants.of(Knowledge.party(c.tx(), c.cid()), c.here()).stream()
				.filter(x -> x.holder().equals(holder)).map(x -> x.cause() + " (" + x.id() + ")").toList()));
		return m;
	}

	/**
	 * Work for a want of theirs, plain or with an advance, a rate or a retainer; or leave, or
	 * service.
	 */
	private static Map<String, Object> work(Kernel.Call c, People.Who who, Promises.Term term) {
		World w = c.w();
		Holder holder = Dealing.holder(w, who);
		Knowledge k = Knowledge.party(c.tx(), c.cid());
		boolean bare = term == Promises.Term.LEAVE || term == Promises.Term.SERVICE;
		Wants.Want want = Promises.want(c.a().what()) ? Wants.find(k, c.a().what()) : null;
		if (!bare && (want == null || !want.holder().equals(holder))) {
			return Kernel.nothing(want != null ? "that is for " + want.holder().words(w) + " to give"
					: "work is promised for a want of theirs: " + String.join(", ", Wants.of(k, c.here()).stream()
							.filter(x -> x.holder().equals(holder)).map(Wants.Want::id).toList()));
		}
		Realm r = holder.realm(w);
		Consent.Grounds g = grounds(c, holder);
		Wants.Want served = want == null ? Wants.of(k, c.here()).stream()
				.filter(x -> x.holder().equals(holder) && x.end() == Wants.End.SERVICE && term == Promises.Term.SERVICE)
				.findFirst().orElse(null) : want;
		if (served != null) {
			g.serves().add(served.cause() + " (weighs " + served.weight() + ")");
		}
		long figure = figure(c, term, want, g, r, holder);
		Noun.Someone n = new Noun.Someone(who);
		Consent.Answer ans = urge(c, who, n.key(), term.word() + " " + c.a().what(), g, c.a().judged(), c.a().skill());
		if (!ans.yes()) {
			return no(c, ans, n.key(), term.word() + " " + c.a().what(), holder);
		}
		long cp = want == null ? 0 : term == Promises.Term.RATE ? figure : want.gp() * Money.GP;
		if (bare) {
			NarrativeService.applyOne(c.tx(), c.cid(), "QUEST", null,
					Map.of("title", term.word() + " of " + (r == null ? holder.words(w) : r.name), "objective",
							term.word(), "status", "ACCEPTED", "notes", "agreed with " + holder.words(w)),
					Promises.BY_RULE);
			return answered(c, "promised", ans);
		}
		String quest = Promises.quest(c.tx(), c.cid(), w, want, cp, "ACCEPTED");
		long advance = term == Promises.Term.ADVANCE ? figure * want.gp() * Money.GP / PERCENT : 0;
		Map<String, Object> m = advance == 0 ? Kernel.carry(c, "promised")
				: Kernel.carry(c, "promised, " + Money.format(advance) + " paid ahead",
						Follow.gives(c, holder.key(w), advance, want.payer(), want.from(), "work ahead"));
		if (advance > 0) {
			Promises.Work open = Promises.open(c.tx(), c.cid(), want.id());
			Promises.set(c.tx(), c.cid(), new Promises.Work(open.quest(), open.want(), open.status(), open.cp(),
					advance, open.payer(), open.from(), 0, World.NONE, World.NONE), "ACCEPTED");
		}
		if (want.end().daily()) {
			wage(c, want, cp, quest, term == Promises.Term.RETAINER ? figure : 0);
		}
		m.put("quest", quest);
		m.put("terms",
				Promises.terms(want.end().daily(), cp, want.from(), holder.words(w), Work.swords(c.tx(), c.cid())));
		m.put("consent", ans.view(List.of()));
		return m;
	}

	private static Map<String, Object> answered(Kernel.Call c, String did, Consent.Answer ans) {
		Map<String, Object> m = Kernel.carry(c, did);
		m.put("consent", ans.view(List.of()));
		return m;
	}

	/**
	 * Work by the day is a wage from its payer while the quest stands (code design kernel, A0): a
	 * daily cash flow for the swords with the band (re-priced as they come and go: wages); a
	 * retainer runs its weeks whether needed or not.
	 */
	private static void wage(Kernel.Call c, Wants.Want want, long cp, String quest, long weeks) {
		long now = GameTime.currentSeq(c.tx(), c.cid());
		var spec = new LinkedHashMap<String, Object>(Map.of("name", want.cause() + " (" + quest + ")", "kind", "MONEY",
				"from", "WORLD", "to", Ref.of(Ref.CHARACTER, Kernel.pc(c.tx(), c.cid()).id()), "amount",
				cp * Work.swords(c.tx(), c.cid()), "schedule", Map.of("kind", "DAILY", "minute_of_day", 0), "condition",
				Map.of("quest", quest, "status", "ACCEPTED")));
		if (weeks > 0) {
			spec.put("end", Calendar.forCampaign(c.tx(), c.cid())
					.dateOf(now + weeks * Promises.DAYS_A_WEEK * WorldStore.MINUTES_PER_DAY));
		}
		CashFlowService.define(c.tx(), c.tx().get("campaign", c.cid()), c.cid(), spec);
	}

	/** Each day's wage for work by the day, for the swords with the band now (point 6). */
	static void wages(Tx tx, long cid) {
		for (Promises.Work x : Promises.of(tx, cid)) {
			if (x.id().end().daily() && x.status().equals("ACCEPTED")) {
				tx.query(
						"SELECT id FROM cash_flow WHERE campaign_id = ? AND json_extract(condition_json, '$.quest') = ?",
						cid, x.quest())
						.forEach(f -> tx.update(AccountService.CASH_FLOW, f.id(),
								Map.of("amount_json", Json.write(Map.of("fixed_cp", x.cp() * Work.swords(tx, cid))))));
			}
		}
	}

	/**
	 * A term's figure, and what it costs them in words: an advance's share of the sum, a rate's
	 * sum, a retainer's weeks; past a hard limit, a limit.
	 */
	private static long figure(
		Kernel.Call c, Promises.Term term, Wants.Want want, Consent.Grounds g, Realm r, Holder holder) {
		World w = c.w();
		List<String> rules = Nature.rules(holder.temper(w));
		Bridge.Act a = c.a();
		switch (term) {
		case ADVANCE -> {
			Deeds.check(a.share() != null && a.share() > 0, "share", "share is the part paid now, in hundredths.");
			long cp = a.share() * want.gp() * Money.GP / PERCENT;
			g.worsens().add("an advance of " + Money.format(cp) + " before the work is done");
			bearing(g, rules, Trait.TRUSTING);
			if (a.share() > MAX_SHARE || want.end() != Wants.End.SETTLE && want.end() != Wants.End.CLEAR) {
				g.limits().add("an advance is at most half, and only on a trouble or a lair");
			} else if (want.payer() != null && want.payer().treasury * Money.GP < cp) {
				g.limits().add("the purse does not hold " + Money.format(cp));
			}
			return a.share();
		}
		case RATE -> {
			Deeds.check(a.coin() != null && a.coin() > 0, "coin",
					"coin is the sum asked for the work (by the day, a sword's day): money, '1 gp 5 sp'.");
			long posted = want.gp() * Money.GP;
			if (a.coin() > posted) {
				g.worsens().add(Money.format(a.coin()) + " in place of the " + Money.format(posted) + " posted");
				bearing(g, rules, Trait.GRASPING);
			}
			if (a.coin() > posted && rules.contains(Nature.rule(Trait.PROUD))) {
				g.limits().add(Nature.rule(Trait.PROUD));
			} else if (a.coin() > posted + posted / ROOM) {
				g.limits().add("more than a quarter over what is offered");
			}
			return a.coin();
		}
		case RETAINER -> {
			Deeds.check(a.weeks() != null && a.weeks() > 0, "weeks", "weeks must be 1 or more.");
			g.worsens().add("a wage for " + a.weeks() + " weeks, needed or not");
			if (want.end() != Wants.End.WALL && want.end() != Wants.End.WATCH) {
				g.limits().add("a retainer is a standing wage for a wall or a watch");
			}
			return a.weeks();
		}
		default -> {
			return 0;
		}
		}
	}

	static void bearing(Consent.Grounds g, List<String> rules, Trait t) {
		if (rules.contains(Nature.rule(t))) {
			g.rules().add(Nature.rule(t));
		}
	}

	/**
	 * The band's word broken on work it promised: its quest abandoned, and the hook records the
	 * wrong.
	 */
	private static Map<String, Object> broken(Kernel.Call c, People.Who who) {
		World w = c.w();
		Promises.Work open = c.a().what() == null ? null : Promises.open(c.tx(), c.cid(), c.a().what());
		if (open == null || !open.holder().equals(Dealing.holder(w, who))) {
			return Kernel.nothing("the band has promised " + new Noun.Someone(who).name(w) + " no such work");
		}
		NarrativeService.applyOne(c.tx(), c.cid(), "QUEST", open.quest(), Map.of("status", "ABANDONED"),
				Promises.BY_RULE);
		return Kernel.carry(c, "the band's word is broken");
	}
}
