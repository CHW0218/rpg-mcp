package se.hirt.mcp.rpg.persistence;

import se.hirt.mcp.rpg.dice.RollService;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Preview (Lore code design "ask first", section 2): a mutation is run in its transaction, which is
 * then rolled back, and what it would do is returned with the campaign's journal position.
 */
public final class Preview {

	/** What the current call asks of its mutation: a preview, or a commit only at this position. */
	public record Ask(boolean preview, Long token) {
	}

	/**
	 * A preview, thrown so nothing after a call's first mutation runs; stale if its token was
	 * passed.
	 */
	public static final class Shown extends RuntimeException {
		public final transient Map<String, Object> result;
		public final Long campaignId;
		public final boolean stale;

		Shown(Map<String, Object> result, Long campaignId, boolean stale) {
			super("preview", null, false, false);
			this.result = result;
			this.campaignId = campaignId;
			this.stale = stale;
		}
	}

	/** Where a changed table's figure goes in the cost block, and the column it is read from. */
	private record Figure(String name, String column) {
	}

	private static final Map<String, Figure> COSTS = Map.of("game_clock", new Figure("minutes", "seq"), "character",
			new Figure("coin_cp", "money_cp"), "account", new Figure("coin_cp", "money_cp"), "inventory_entry",
			new Figure("supplies", "quantity"), "cash_flow_run", new Figure("due_cp", "amount_cp"));

	/** The acts that move the party along a journey. */
	private static final java.util.Set<String> JOURNEYS = java.util.Set.of("move_party", "continue_journey");
	private static final long SECONDS_PER_MINUTE = 60;

	private static final ThreadLocal<Ask> ASK = new ThreadLocal<>();

	private Preview() {
	}

	/** Set by the tool layer for one call; null clears it. */
	public static void ask(Ask ask) {
		ASK.set(ask);
	}

	static Ask asked() {
		return ASK.get();
	}

	/** The campaign's journal position: the token a preview gives and a commit may carry. */
	static long position(Tx tx, long campaignId) {
		return tx.count("SELECT COALESCE(MAX(id), 0) FROM journal_entry WHERE campaign_id = ?", campaignId);
	}

	/** Runs the work drawing no die, a roll ending it; the caller rolls the transaction back. */
	static Shown run(Tx tx, Database.Mutation m, Function<Tx, Map<String, Object>> work, Long token, boolean stale) {
		var out = new LinkedHashMap<String, Object>();
		RollService.previewing(true);
		try {
			out.putAll(work.apply(tx));
		} catch (RollService.Unrolled unrolled) {
			var roll = new LinkedHashMap<String, Object>();
			roll.put("dice", unrolled.dice);
			if (m.args() instanceof Map<?, ?> args && args.get("difficulty") != null) {
				roll.put("difficulty", args.get("difficulty"));
			}
			roll.put("known", "as far as known before the engine resolves it");
			out.put("would_roll", roll);
		} finally {
			RollService.previewing(false);
		}
		Map<String, Object> shown = stoppedOnTheRoad(m, out) ? planned(tx, m, out) : out;
		List<Map<String, Object>> unpaid = se.hirt.mcp.rpg.economy.Scheduler.unpaid(tx);
		if (!unpaid.isEmpty()) {
			// When the purse runs out: each flow it would leave unpaid, and since when.
			shown.put("unpaid", unpaid);
		}
		shown.put("preview", true);
		shown.put("token", token);
		shown.computeIfAbsent("cost", k -> cost(tx));
		return new Shown(shown, m.campaignId(), stale);
	}

	private static boolean stoppedOnTheRoad(Database.Mutation m, Map<String, Object> out) {
		return JOURNEYS.contains(m.operation())
				&& (out.containsKey("would_roll") || Boolean.TRUE.equals(out.get("interrupted")));
	}

	/**
	 * A journey the preview stopped short is shown as planned: the whole time left (or asked for),
	 * and that the road may interrupt it. What would fall due over that time is not known without
	 * running it, so the cost holds the minutes only.
	 */
	private static Map<String, Object> planned(Tx tx, Database.Mutation m, Map<String, Object> out) {
		Row j = tx
				.queryOne("SELECT * FROM travel_journey WHERE campaign_id = ? AND status IN ('ACTIVE', 'INTERRUPTED')",
						m.campaignId())
				.orElseThrow();
		long done = tx.undoOps().stream()
				.filter(op -> "travel_journey".equals(op.get("table")) && ((Number) op.get("pk")).longValue() == j.id())
				.findFirst()
				.map(op -> op.get("row") instanceof Map<?, ?> r ? ((Number) r.get("elapsed_seconds")).longValue() : 0L)
				.orElse(j.lng("elapsed_seconds"));
		long left = j.lng("total_seconds") - done;
		if (m.args() instanceof Map<?, ?> args && args.get("seconds") instanceof Number asked) {
			left = Math.min(left, asked.longValue());
		}
		var plan = new LinkedHashMap<String, Object>();
		plan.put("journey", Ref.of("journey", j.id()));
		plan.put("status", "PLANNED");
		plan.put("from", Ref.ofNullable(Ref.LOCATION, j.lng("from_location_id")));
		plan.put("destination", Ref.of(Ref.LOCATION, j.lng("to_location_id")));
		plan.put("route", out.getOrDefault("route", Json.readList(j.str("route_json"))));
		plan.put("total_seconds", j.lng("total_seconds"));
		plan.put("progress_seconds", done);
		plan.put("remaining_seconds", left);
		plan.put("road", "the road may interrupt it");
		plan.put("cost", Map.of("minutes", Math.ceilDiv(left, SECONDS_PER_MINUTE)));
		if (out.containsKey("meta")) {
			plan.put("meta", out.get("meta"));
		}
		return plan;
	}

	/**
	 * What the act changes, read from its undo records: minutes of the clock, coin by purse, items
	 * by kind, and what cash flows fell due, by name.
	 */
	private static Map<String, Object> cost(Tx tx) {
		var first = new LinkedHashMap<String, Map<String, Object>>();
		tx.undoOps().forEach(op -> first.putIfAbsent(op.get("table") + ":" + op.get("pk"), op));
		var cost = new LinkedHashMap<String, Object>();
		for (Map<String, Object> op : first.values()) {
			String table = (String) op.get("table");
			long pk = ((Number) op.get("pk")).longValue();
			Map<?, ?> before = (Map<?, ?>) op.get("row");
			Row after = tx.find(table, pk).orElse(null);
			Figure figure = COSTS.get(table);
			long d = figure == null ? 0 : change(before, after, figure.column());
			if (d == 0 || table.equals("game_clock") && before == null) {
				continue;
			}
			Object key = switch (table) {
			case "game_clock" -> null;
			case "inventory_entry" -> (after != null ? after.asMap() : before).get("content_ref");
			case "cash_flow_run" -> tx.get("cash_flow", after.lng("cash_flow_id")).str("name");
			default -> Ref.of(table, pk);
			};
			if (key == null) {
				cost.put(figure.name(), d);
			} else {
				@SuppressWarnings("unchecked")
				var entries = (Map<Object, Long>) cost.computeIfAbsent(figure.name(),
						k -> new LinkedHashMap<Object, Long>());
				entries.merge(key, d, Long::sum);
			}
		}
		return cost;
	}

	/** A column's change; a row the act inserted or deleted counts as zero on the other side. */
	private static long change(Map<?, ?> before, Row after, String column) {
		long now = after == null || after.lng(column) == null ? 0 : after.lng(column);
		return now - (before == null || before.get(column) == null ? 0 : ((Number) before.get(column)).longValue());
	}
}
