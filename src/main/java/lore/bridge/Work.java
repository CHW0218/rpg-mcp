package lore.bridge;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.ground.Place;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.economy.AccountService;
import se.hirt.mcp.rpg.economy.MoneyRef;
import se.hirt.mcp.rpg.narrative.NarrativeService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.rules.Money;
import se.hirt.mcp.rpg.session.GameTime;

/** Work taken, done and reported (code design stage 5a, section 2; wants, sections 3 and 4). */
final class Work {
	static final int DROPPED_STANDING = -5;
	/** A delve's take, and a claim on one (code design stage 7, A2). */
	static final String FOUND = "Nothing to report: what it holds is the party's.";
	static final String ON_REPORT = "on report";
	private static final String BY_RULE = "MECHANICAL_CONSEQUENCE";

	enum State {
		TAKEN, RESOLVED, OVERTAKEN, DROPPED, OWED, DONE
	}

	/** Who pays the work, in what words, how much in all, and the standing it adds. */
	record Owed(Realm payer, String words, int coin, int standing) {
	}

	private Work() {
	}

	/** take: the engine quest for a lead, bound to it, with where to report. */
	static Map<String, Object> take(Tx tx, long cid, World w, String id) {
		Map<String, Object> lead = Leads.find(Knowledge.party(tx, cid), WorldSync.bound(tx, cid), id, 1);
		Leads.Id lid = Leads.Id.parse(id);
		check(lid.end().taken(), "Only a trouble, a lair, a site to delve, an escort, a watch, a wall or word to carry "
				+ "is taken; the rest is asked for with world:ACT propose.");
		// Only work still being done stops a new taking: work done and only owed for does not.
		check(Binds.taking(tx, cid, id) == 0, "Lead " + id + " is already taken.");
		String from = (String) lead.get("from");
		String report = lid.end() == Wants.End.DELVE ? FOUND
				: report(w, lid, from == null ? null : People.realm(w, from).orElse(null));
		var changes = new LinkedHashMap<String, Object>(
				Map.of("title", lead.get("cause"), "objective", lead.get("cause"), "status", "ACCEPTED"));
		changes.put("notes", report);
		changes.put("location", lead.get("place"));
		if (lead.get("pay") != null) {
			changes.put("rewards", Map.of("gp", lead.get("pay"), "terms", lead.get("paid"), "from", from));
		}
		changes.values().removeIf(v -> v == null);
		String quest = (String) NarrativeService.applyOne(tx, cid, "QUEST", null, changes, BY_RULE).get("ref");
		Binds.insert(tx, cid, Binds.Kind.WORK, quest, id, State.TAKEN.name());
		var m = new LinkedHashMap<String, Object>(Map.of("quest", quest, "lead", id));
		m.put("report", report);
		return m;
	}

	/** resolve: the deed that fits the lead, with how; no coin moves. */
	static Map<String, Object> resolve(Tx tx, long cid, World w, String quest, String lead, String how) {
		Binds.Bind b = bind(tx, cid, quest, lead);
		check(b == null || b.state().equals(State.TAKEN.name()),
				b == null ? "" : "That work is " + b.state().toLowerCase() + ": " + summary(tx, b));
		Leads.Id lid = Leads.Id.parse(b == null ? lead : b.worldRef());
		// Work done unasked is a taking of its own.
		long taking = b != null ? b.id()
				: Binds.insert(tx, cid, Binds.Kind.WORK, null, lid.toString(), State.TAKEN.name());
		Deeds.Deed d = Deeds.work(tx, cid, w, lid, how, Binds.deeds(tx, cid, Binds.byId(tx, taking)));
		int first = w.log.size();
		WorldStore.act(tx, cid, d, taking);
		WorldSync.months(tx, cid, w, first);
		State state = d.amount() == 0 ? State.DONE : State.RESOLVED;
		Place site = lid.end() == Wants.End.DELVE ? Traces.site(w, d.target()) : null;
		Binds.state(tx, Binds.byId(tx, taking), state.name());
		Map<String, Object> m = Traces.changed(w, d, first, Knowledge.regard(Knowledge.learned(tx, cid)));
		String report = state == State.DONE ? null : report(w, lid, payer(w, d));
		if (b != null && b.engineRef() != null) {
			quest(tx, cid, b.engineRef(), state == State.DONE ? "status" : "objective",
					state == State.DONE ? "COMPLETED" : report);
			m.put("quest", b.engineRef());
		}
		m.put("report", report);
		if (site != null) {
			Holds holds = Holds.of(w, site, false);
			credit(tx, cid, holds.coin(), site.name());
			m.put("found", holds.view());
		}
		return m;
	}

	/**
	 * claim: what is still owed, where the payer can be found; a payer short of coin pays what it
	 * holds and owes the rest, claimed later.
	 */
	static Map<String, Object> claim(Tx tx, long cid, World w, int here, String quest, String lead) {
		Binds.Bind b = bind(tx, cid, quest, lead);
		check(Leads.Id.parse(b != null ? b.worldRef() : lead).end() != Wants.End.DELVE, FOUND);
		check(b != null, "Nothing is owed for " + lead + ": resolve it first.");
		if (b.state().equals(State.OWED.name())) {
			return Owing.repay(tx, cid, w, here, b);
		}
		check(b.state().equals(State.TAKEN.name()) || b.state().equals(State.RESOLVED.name()),
				"Nothing is owed: that work is " + b.state().toLowerCase() + ". " + summary(tx, b));
		Leads.Id lid = Leads.Id.parse(b.worldRef());
		List<Deeds.Deed> deeds = Binds.deeds(tx, cid, b);
		Owed o = owed(tx, cid, w, b, lid, deeds);
		check(where(w, lid, o.payer).contains(here), "R" + report(w, lid, o.payer).substring(1) + ".");
		check(o.payer == null || o.payer.alive, "The crown that posted it is no more.");
		// Never below nothing: more paid than owed closes the work.
		int due = Math.max(0, o.coin - Bargain.paid(deeds, b.worldRef()));
		int paid = o.payer == null ? due : Math.clamp(o.payer.treasury, 0, due);
		Deeds.Deed claim = Deeds.made(tx, cid, w, Deeds.Kind.CLAIM, lid.province(), o.payer == null ? paid : -paid,
				o.payer == null ? World.NONE : o.payer.id, o.payer == null || paid < due ? 0 : o.standing,
				o.words + (paid < due ? ", short of " + (due - paid) : ""), null).on(b.worldRef());
		int first = w.log.size();
		WorldStore.act(tx, cid, claim, b.id());
		WorldSync.months(tx, cid, w, first);
		credit(tx, cid, paid, o.words);
		Binds.state(tx, b, (paid < due ? State.RESOLVED : State.DONE).name());
		if (b.engineRef() != null && paid == due) {
			quest(tx, cid, b.engineRef(), "status", "COMPLETED");
		}
		Map<String, Object> m = Traces.changed(w, claim, first, Knowledge.regard(Knowledge.learned(tx, cid)));
		m.put("pay", Map.of("gp", paid, "owed", due, "from", o.words));
		m.put("quest", b.engineRef());
		m.values().removeIf(v -> v == null);
		return m;
	}

	/**
	 * What the work comes to: a wage's days at its rate and word carried at its sum, from the
	 * quest; a trouble or lair at what its deed owes. A rate agreed stands in for what was offered.
	 */
	static Owed owed(Tx tx, long cid, World w, Binds.Bind b, Leads.Id lid, List<Deeds.Deed> deeds) {
		if (lid.end().daily() || lid.end() == Wants.End.TELL) {
			Map<?, ?> rewards = (Map<?, ?>) tx.get("quest", Ref.id(b.engineRef(), "quest")).map("payload_json")
					.get("rewards");
			String from = (String) rewards.get("from");
			Realm payer = People.realm(w, from).orElse(null);
			int gp = Bargain.agreed(deeds, b.worldRef(), Bargain.Term.RATE, ((Number) rewards.get("gp")).intValue());
			if (lid.end() == Wants.End.TELL) {
				int event = Integer.parseInt(lid.tag().substring(1));
				check(deeds.stream()
						.anyMatch(d -> d.kind() == Deeds.Kind.TELL && d.target() == event
								&& where(w, lid, payer).contains(d.amount())),
						"Tell it at the court first: world:ACT tell.");
				return new Owed(payer, from, gp, Deeds.WAGE_STANDING);
			}
			// From the day taken, as a claim is dated by its day: a later claim counts the same days.
			long since = tx.get("quest", Ref.id(b.engineRef(), "quest")).lng("game_seq") / WorldStore.MINUTES_PER_DAY
					* WorldStore.MINUTES_PER_DAY;
			long until = deeds.stream().filter(d -> d.kind() == Deeds.Kind.CLAIM && b.worldRef().equals(d.want()))
					.mapToLong(d -> WorldStore.minute(d.month(), d.day())).findFirst()
					.orElse(GameTime.currentSeq(tx, cid));
			// A retainer is paid for its weeks, needed or not; a wage for each sword of the band.
			int days = Math.max((int) ((until - since) / WorldStore.MINUTES_PER_DAY),
					Bargain.DAYS_A_WEEK * Bargain.agreed(deeds, b.worldRef(), Bargain.Term.RETAINER, 0));
			return new Owed(payer, from, days * gp * swords(tx, cid), Deeds.WAGE_STANDING);
		}
		check(b.state().equals(State.RESOLVED.name()), "Resolve it first: world:ACT resolve.");
		Deeds.Deed done = deeds.reversed().stream()
				.filter(d -> b.worldRef().equals(d.want())
						&& (d.kind() == Deeds.Kind.SETTLE || d.kind() == Deeds.Kind.CLEAR_LAIR))
				.findFirst().orElse(null);
		check(done != null, "The world has no deed of the party for " + b.worldRef() + ".");
		Realm payer = payer(w, done);
		return new Owed(payer, payer != null ? payer.name : "the town of " + w.provinces[lid.province()].name,
				Math.abs(done.amount()), done.standing());
	}

	/**
	 * The engine changed a quest's status: a bound quest is completed only by its claim; a dropped
	 * bounty costs standing at the next visit.
	 */
	static void onQuest(Tx tx, long cid, long questId, String status) {
		Binds.Bind b = Binds.byEngine(tx, cid, Ref.of("quest", questId));
		if (b == null || b.state().equals(State.DONE.name())) {
			return;
		}
		if (status.equals("COMPLETED")) {
			throw RpgException.notAllowed("This quest is bound to the world's lead " + b.worldRef()
					+ " and is completed by world:ACT claim. Still owed: "
					+ (b.state().equals(State.RESOLVED.name()) ? "the pay, " + summary(tx, b)
							: b.state().equals(State.TAKEN.name()) ? "the work: world:ACT resolve (wages: claim)."
									: summary(tx, b)));
		}
		if (status.equals("FAILED") || status.equals("ABANDONED")) {
			Object rewards = tx.get("quest", questId).map("payload_json").get("rewards");
			boolean bounty = b.state().equals(State.TAKEN.name()) && rewards instanceof Map<?, ?> r
					&& ON_REPORT.equals(r.get("terms"))
					&& People.realm(WorldStore.world(tx, cid), String.valueOf(r.get("from"))).isPresent();
			boolean advanced = b.state().equals(State.TAKEN.name())
					&& Bargain.paid(Binds.deeds(tx, cid, b), b.worldRef()) > 0;
			if (advanced) {
				Owing.broken(tx, cid, WorldStore.world(tx, cid), b);
			}
			Binds.state(tx, b, (advanced ? State.OWED : bounty ? State.DROPPED : State.DONE).name());
		}
	}

	/** A lead of a kind that is taken, and not taken already. */
	static boolean takeable(Tx tx, long cid, String lead) {
		return Leads.Id.parse(lead).end().taken() && Binds.taking(tx, cid, lead) == 0;
	}

	/** The latest open work on a lead, or null. */
	private static Binds.Bind open(Tx tx, long cid, String lead) {
		return Binds.all(tx, cid, Binds.Kind.WORK).stream()
				.filter(b -> b.worldRef().equals(lead)
						&& (b.state().equals(State.TAKEN.name()) || b.state().equals(State.RESOLVED.name())))
				.reduce((a, z) -> z).orElse(null);
	}

	/** By its quest, or the open work on a lead; null for a lead nobody took or resolved. */
	static Binds.Bind bind(Tx tx, long cid, String quest, String lead) {
		if (quest == null) {
			check(lead != null, "Name the quest or the lead.");
			return open(tx, cid, Leads.Id.parse(lead).toString());
		}
		Binds.Bind b = Binds.byEngine(tx, cid, Ref.of("quest", Ref.id(quest, "quest")));
		if (b == null || b.kind() != Binds.Kind.WORK) {
			throw RpgException.notFound(quest + " bound to a lead");
		}
		return b;
	}

	/**
	 * Where it is reported: an escort where the goods went, word at the court, a wage in its town,
	 * other work in its town or at the paying realm's capital.
	 */
	private static List<Integer> where(World w, Leads.Id lid, Realm payer) {
		Realm owner = w.realm(w.provinces[lid.province()].owner);
		return switch (lid.end()) {
		case ESCORT -> List.of(lid.place());
		case TELL -> owner == null ? List.of() : List.of(owner.capital);
		case WATCH, WALL -> List.of(lid.province());
		default -> payer == null ? List.of(lid.province()) : List.of(lid.province(), payer.capital);
		};
	}

	/** "report to {who} at {town}", or at the payer's capital too. */
	private static String report(World w, Leads.Id lid, Realm payer) {
		String who = lid.end() == Wants.End.TELL ? "the court" : lid.holder().words(w);
		return "report to " + who + " at "
				+ String.join(" or ", where(w, lid, payer).stream().distinct().map(p -> w.provinces[p].name).toList());
	}

	private static Realm payer(World w, Deeds.Deed d) {
		return d.amount() < 0 ? w.realm(d.realm()) : null;
	}

	/** The quest's report line or overtaking, as the bridge wrote it. */
	private static String summary(Tx tx, Binds.Bind b) {
		if (b.engineRef() == null) {
			return b.worldRef();
		}
		Map<String, Object> q = tx.get("quest", Ref.id(b.engineRef(), "quest")).map("payload_json");
		return String.valueOf(q.getOrDefault("summary", q.getOrDefault("objective", q.get("notes"))));
	}

	static void quest(Tx tx, long cid, String ref, String key, Object value) {
		NarrativeService.applyOne(tx, cid, "QUEST", ref, Map.of(key, value), BY_RULE);
	}

	/** The band's swords: the engine party's active members, at least one. */
	static int swords(Tx tx, long cid) {
		return (int) Math.max(1,
				tx.count("SELECT COUNT(*) FROM party_membership WHERE campaign_id = ? AND state = 'ACTIVE'", cid));
	}

	/** Into the player character's purse, or out of it, by the engine's own money function. */
	static void credit(Tx tx, long cid, int coin, String from) {
		Row pc = tx.queryOne("SELECT c.* FROM character c JOIN player_control_assignment a ON a.character_id = c.id "
				+ "WHERE a.campaign_id = ? AND a.active = 1 ORDER BY a.id LIMIT 1", cid).orElseThrow();
		MoneyRef purse = new MoneyRef(MoneyRef.Kind.CHARACTER, pc.id());
		long cp = (long) coin * Money.GP;
		if (cp != 0) {
			purse.adjust(tx, cid, cp);
			AccountService.moneyFlowEvent(tx, cid, cp > 0 ? MoneyRef.WORLD : purse, cp > 0 ? purse : MoneyRef.WORLD,
					Math.abs(cp), Money.format(Math.abs(cp)) + (cp > 0 ? " to " : " from ") + pc.str("name")
							+ (cp > 0 ? " from " : " to ") + from + ".",
					"NOTABLE", null, null, null);
		}
	}

	private static void check(boolean ok, String message) {
		Deeds.check(ok, "lead", message);
	}
}
