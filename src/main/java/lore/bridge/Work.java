package lore.bridge;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.report.Chronicle;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.economy.AccountService;
import se.hirt.mcp.rpg.economy.MoneyRef;
import se.hirt.mcp.rpg.narrative.NarrativeService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.rules.Money;
import se.hirt.mcp.rpg.session.GameTime;

/** Work taken, done and reported (code design stage 5a, section 2). */
final class Work {
	static final int DROPPED_STANDING = -5;
	private static final Set<Leads.Kind> TAKEN = EnumSet.of(Leads.Kind.LAIR, Leads.Kind.TROUBLE, Leads.Kind.DELVE,
			Leads.Kind.ESCORT, Leads.Kind.WATCH);
	private static final Set<Leads.Kind> WAGES = EnumSet.of(Leads.Kind.ESCORT, Leads.Kind.WATCH);
	private static final String BY_RULE = "MECHANICAL_CONSEQUENCE";

	enum State {
		TAKEN, RESOLVED, OVERTAKEN, DROPPED, DONE
	}

	private Work() {
	}

	/** take: the engine quest for a lead, bound to it, with where to report. */
	static Map<String, Object> take(Tx tx, long cid, World w, int here, String id) {
		Map<String, Object> lead = Leads.find(w, WorldSync.bound(tx, cid), WorldStore.days(tx, cid), here,
				Deeds.rows(tx, cid), id);
		Leads.Id lid = Leads.Id.parse(id);
		check(TAKEN.contains(lid.kind()), "Only a lair, a trouble, a site to delve, an escort or the watch is taken.");
		check(open(tx, cid, id) == null, "Lead " + id + " is already taken.");
		String who = (String) lead.get("who");
		String report = who == null ? null : report(w, lid, People.realm(w, who).orElse(null), who);
		var changes = new LinkedHashMap<String, Object>(
				Map.of("title", lead.get("what"), "objective", lead.get("what"), "status", "ACCEPTED"));
		changes.put("notes", report);
		changes.put("location", lead.get("place"));
		if (lead.get("pay") != null) {
			changes.put("rewards", Map.of("coin", lead.get("pay"), "terms", lead.get("terms"), "from", who));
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
		String id = b == null ? lead : b.worldRef();
		Leads.Id lid = Leads.Id.parse(id);
		Deeds.Deed d = Deeds.work(tx, cid, w, lid, how);
		int first = w.log.size();
		WorldStore.act(tx, cid, d);
		WorldSync.months(tx, cid, w, first);
		State state = d.amount() == 0 ? State.DONE : State.RESOLVED;
		if (b == null) {
			Binds.insert(tx, cid, Binds.Kind.WORK, null, id, state.name());
		} else {
			Binds.state(tx, b, state.name());
		}
		Map<String, Object> m = Traces.changed(w, d, first, Deeds.standing(Deeds.rows(tx, cid)));
		Realm payer = payer(w, d);
		String report = state == State.DONE ? null
				: report(w, lid, payer, payer != null ? payer.name : "the town of " + w.provinces[lid.province()].name);
		if (b != null && b.engineRef() != null) {
			quest(tx, cid, b.engineRef(), state == State.DONE ? "status" : "objective",
					state == State.DONE ? "COMPLETED" : report);
			m.put("quest", b.engineRef());
		}
		m.put("report", report);
		return m;
	}

	/** claim: the pay, where the payer can be found, for work the world has from the party. */
	static Map<String, Object> claim(Tx tx, long cid, World w, int here, String quest, String lead) {
		Binds.Bind b = bind(tx, cid, quest, lead);
		check(b != null, "Nothing is owed for " + lead + ": resolve it first.");
		check(b.state().equals(State.TAKEN.name()) || b.state().equals(State.RESOLVED.name()),
				"Nothing is owed: that work is " + b.state().toLowerCase() + ". " + summary(tx, b));
		Leads.Id lid = Leads.Id.parse(b.worldRef());
		Province p = w.provinces[lid.province()];
		boolean wage = WAGES.contains(lid.kind());
		Realm payer;
		int coin, standing;
		String words;
		if (wage) {
			long since = tx.get("quest", Ref.id(b.engineRef(), "quest")).lng("game_seq");
			int days = (int) ((GameTime.currentSeq(tx, cid) - since) / WorldStore.MINUTES_PER_DAY);
			boolean watch = lid.kind() == Leads.Kind.WATCH;
			payer = watch ? w.realm(p.owner) : null;
			coin = days * (watch ? Leads.WATCH_WAGE : Leads.ESCORT_WAGE);
			standing = Deeds.WAGE_STANDING;
			words = payer != null ? payer.name
					: "merchants of " + w.provinces[Integer.parseInt(lid.about().substring(1))].name;
		} else {
			check(b.state().equals(State.RESOLVED.name()), "Resolve it first: world:ACT resolve.");
			Deeds.Deed done = Deeds.rows(tx, cid).reversed().stream().filter(d -> fits(d, lid)).findFirst()
					.orElse(null);
			check(done != null, "The world has no deed of the party for " + b.worldRef() + ".");
			payer = payer(w, done);
			coin = Math.abs(done.amount());
			standing = done.standing();
			words = payer != null ? payer.name : "the town of " + p.name;
		}
		check(here == p.id || payer != null && !wage && here == payer.capital,
				"Report " + report(w, lid, payer, words).substring("report ".length()) + ".");
		check(payer == null || payer.alive, "The crown that posted it is no more.");
		int paid = payer == null ? coin : Math.clamp(payer.treasury, 0, coin);
		Deeds.Deed claim = Deeds.made(tx, cid, w, Deeds.Kind.CLAIM, p.id, payer == null ? paid : -paid,
				payer == null ? World.NONE : payer.id, payer == null ? 0 : standing,
				words + (paid < coin ? ", short of " + (coin - paid) : ""), null);
		int first = w.log.size();
		WorldStore.act(tx, cid, claim);
		WorldSync.months(tx, cid, w, first);
		credit(tx, cid, paid, words);
		Binds.state(tx, b, State.DONE.name());
		if (b.engineRef() != null) {
			quest(tx, cid, b.engineRef(), "status", "COMPLETED");
		}
		Map<String, Object> m = Traces.changed(w, claim, first, Deeds.standing(Deeds.rows(tx, cid)));
		m.put("pay", Map.of("coin", paid, "owed", coin, "from", words));
		m.put("quest", b.engineRef());
		m.values().removeIf(v -> v == null);
		return m;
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
					&& String.valueOf(r.get("terms")).startsWith(Leads.BOUNTY)
					&& People.realm(WorldStore.world(tx, cid), String.valueOf(r.get("from"))).isPresent();
			Binds.state(tx, b, (bounty ? State.DROPPED : State.DONE).name());
		}
	}

	/**
	 * After months have run: a taken lead whose thing ended by another cause is overtaken, with the
	 * event that did it. Returns a line for each.
	 */
	static List<String> overtaken(Tx tx, long cid, World w, int firstEvent) {
		List<String> lines = new ArrayList<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			Leads.Id lid = Leads.Id.parse(b.worldRef());
			Province p = w.provinces[lid.province()];
			boolean gone = lid.kind() == Leads.Kind.TROUBLE
					? Troubles.of(p).stream().noneMatch(t -> t.kind().name().equals(lid.about()))
					: lid.kind() == Leads.Kind.LAIR && p.lair() == null;
			if (b.state().equals(State.TAKEN.name()) && gone) {
				List<Event> events = w.log.events();
				String line = "Overtaken: " + events.subList(firstEvent, events.size()).reversed().stream()
						.filter(e -> e.namedProvinces().contains(p.id)
								&& (e instanceof Event.TroubleEnded || e instanceof Event.LairCleared))
						.findFirst().map(e -> Chronicle.line(w, e)).orElse(p.name + ".");
				Binds.state(tx, b, State.OVERTAKEN.name());
				quest(tx, cid, b.engineRef(), "summary", line);
				lines.add(line);
			}
		}
		return lines;
	}

	/**
	 * A dropped bounty lowers the payer's opinion when the party stands where it would have
	 * reported.
	 */
	static void dropped(Tx tx, long cid, World w, int here) {
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			if (!b.state().equals(State.DROPPED.name())) {
				continue;
			}
			Map<String, Object> rewards = tx.get("quest", Ref.id(b.engineRef(), "quest")).map("payload_json");
			Realm r = People.realm(w, String.valueOf(((Map<?, ?>) rewards.get("rewards")).get("from"))).orElse(null);
			if (r == null) {
				Binds.state(tx, b, State.DONE.name());
			} else if (here == Leads.Id.parse(b.worldRef()).province() || here == r.capital) {
				WorldStore.act(tx, cid, Deeds.made(tx, cid, w, Deeds.Kind.STANDING, r.id, 0, r.id, DROPPED_STANDING,
						"a bounty taken and dropped", null));
				Binds.state(tx, b, State.DONE.name());
			}
		}
	}

	/** A lead of a kind that is taken, and not taken already. */
	static boolean takeable(Tx tx, long cid, String lead) {
		return TAKEN.contains(Leads.Id.parse(lead).kind()) && open(tx, cid, lead) == null;
	}

	/** The open work on a lead, or null. */
	private static Binds.Bind open(Tx tx, long cid, String lead) {
		return Binds.all(tx, cid, Binds.Kind.WORK).stream()
				.filter(b -> b.worldRef().equals(lead)
						&& (b.state().equals(State.TAKEN.name()) || b.state().equals(State.RESOLVED.name())))
				.findFirst().orElse(null);
	}

	/** By its quest, or the open work on a lead; null for a lead nobody took or resolved. */
	private static Binds.Bind bind(Tx tx, long cid, String quest, String lead) {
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

	/** "report to {who} at {town}", or at the payer's capital too for a realm's bounty. */
	private static String report(World w, Leads.Id lid, Realm payer, String who) {
		Province p = w.provinces[lid.province()];
		boolean capital = payer != null && !WAGES.contains(lid.kind()) && payer.capital != World.NONE
				&& payer.capital != p.id;
		return "report to " + who + " at " + p.name + (capital ? " or " + w.provinces[payer.capital].name : "");
	}

	private static Realm payer(World w, Deeds.Deed d) {
		return d.amount() < 0 ? w.realm(d.realm()) : null;
	}

	/** The deed that resolved a lead of this kind and target. */
	private static boolean fits(Deeds.Deed d, Leads.Id lid) {
		return switch (lid.kind()) {
		case TROUBLE ->
			d.kind() == Deeds.Kind.SETTLE && d.target() == lid.province() && d.trouble().name().equals(lid.about());
		case LAIR -> d.kind() == Deeds.Kind.CLEAR_LAIR && d.target() == lid.province();
		default -> d.kind() == Deeds.Kind.EMPTY_SITE && d.target() == Integer.parseInt(lid.about().substring(1));
		};
	}

	/** The quest's report line or overtaking, as the bridge wrote it. */
	private static String summary(Tx tx, Binds.Bind b) {
		if (b.engineRef() == null) {
			return b.worldRef();
		}
		Map<String, Object> q = tx.get("quest", Ref.id(b.engineRef(), "quest")).map("payload_json");
		return String.valueOf(q.getOrDefault("summary", q.getOrDefault("objective", q.get("notes"))));
	}

	private static void quest(Tx tx, long cid, String ref, String key, Object value) {
		NarrativeService.applyOne(tx, cid, "QUEST", ref, Map.of(key, value), BY_RULE);
	}

	/** Into the player character's purse by the engine's own money function. */
	private static void credit(Tx tx, long cid, int coin, String from) {
		Row pc = tx.queryOne("SELECT c.* FROM character c JOIN player_control_assignment a ON a.character_id = c.id "
				+ "WHERE a.campaign_id = ? AND a.active = 1 ORDER BY a.id LIMIT 1", cid).orElseThrow();
		MoneyRef purse = new MoneyRef(MoneyRef.Kind.CHARACTER, pc.id());
		long cp = (long) coin * Money.GP;
		if (cp > 0) {
			purse.adjust(tx, cid, cp);
			AccountService.moneyFlowEvent(tx, cid, MoneyRef.WORLD, purse, cp,
					Money.format(cp) + " to " + pc.str("name") + " from " + from + ".", "NOTABLE", null, null, null);
		}
	}

	private static void check(boolean ok, String message) {
		Deeds.check(ok, "lead", message);
	}
}
