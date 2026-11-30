package se.hirt.mcp.rpg.session;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import lore.bridge.Bridge;
import se.hirt.mcp.rpg.persistence.Database;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;

/**
 * What a stride of time or a journey returns (Lore CODE-DESIGN-POLISH 3): who came first, then pay
 * and keep as one line a flow with its totals, then what touches people the band has met, news near
 * and far, and the rest; never longer than MAX_CHARS, and what is cut is said with where to ask.
 */
public final class Digest {
	/** The result without its meta; the meta's `now` is at most 900 more. */
	static final int MAX_CHARS = 2_900;
	private static final long MINUTE = 60, HOUR = 60 * MINUTE, DAY = 24 * HOUR;
	private static final String CUT = " more: world:VIEW here for news, economy:LIST_CASH_FLOWS for pay";

	private Digest() {
	}

	/** rest_time ADVANCE. */
	public static Map<String, Object> stride(Database db, String campaign, Map<String, Object> result) {
		var out = new LinkedHashMap<String, Object>();
		Map<?, ?> from = (Map<?, ?>) result.get("from"), to = (Map<?, ?>) result.get("to");
		long minutes = ((Number) to.get("sequence")).longValue() - ((Number) from.get("sequence")).longValue();
		// Counted as the pay is: by the days that began (a day's keep and wages fall at its start).
		long begun = ((Number) to.get("sequence")).longValue() / GameTime.MINUTES_PER_DAY
				- ((Number) from.get("sequence")).longValue() / GameTime.MINUTES_PER_DAY;
		out.put("passed",
				(minutes >= 60 ? count(minutes / 60, "hour") : count(minutes, "minute"))
						+ (begun > 0 ? " and " + count(begun, "new day") : "") + " passed, from " + from.get("display")
						+ " to " + to.get("display"));
		return digest(db, campaign, result, out, ((Number) from.get("sequence")).longValue(),
				((Number) to.get("sequence")).longValue());
	}

	/**
	 * world_travel MOVE_PARTY and CONTINUE_JOURNEY: where the band is, and what the road brought.
	 */
	public static Map<String, Object> journey(Database db, String campaign, Map<String, Object> result) {
		var out = new LinkedHashMap<String, Object>();
		for (String key : List.of("journey", "status", "active", "destination", "current_location")) {
			if (result.get(key) != null) {
				out.put(key, result.get(key));
			}
		}
		long seconds = result.get("elapsed_seconds") instanceof Number n ? n.longValue() : 0;
		out.put("passed",
				seconds == 0 ? "no time"
						: "on the road for " + (seconds >= DAY ? count(seconds / DAY, "day") : "")
								+ (seconds % DAY < HOUR ? ""
										: (seconds >= DAY ? " and " : "") + count(seconds % DAY / HOUR, "hour"))
								+ (result.get("nights_rested") instanceof Number n && n.intValue() > 0
										? ", " + count(n.longValue(), "night") + " of long rest" : ""));
		if (result.get("opportunity") instanceof Map<?, ?> o && !o.isEmpty()) {
			out.put("stopped_by", o.get("hooks") == null ? List.of(String.valueOf(o.get("kind"))) : o.get("hooks"));
			out.put("then", "world_travel:RESOLVE_OPPORTUNITY, then MOVE_PARTY to the same place goes on");
		}
		if (result.get("arrived_at") instanceof Map<?, ?> at) {
			out.put("arrived", at.get("name") + " (" + at.get("ref") + ")");
		}
		long now = ((Number) ((Map<?, ?>) result.getOrDefault("game_time", Map.of("sequence", 0))).get("sequence"))
				.longValue();
		return digest(db, campaign, result, out, now - seconds / MINUTE, now);
	}

	private static Map<String, Object> digest(
		Database db, String campaign, Map<String, Object> result, Map<String, Object> out, long from, long to) {
		long cid = Ref.id(campaign, Ref.CAMPAIGN);
		List<?> consequences = (List<?>) result.getOrDefault("consequences", List.of());
		if (Boolean.TRUE.equals(result.get("interrupted")) && result.get("interruptions") instanceof List<?> i) {
			out.put("stopped_by", i.stream().map(c -> c instanceof Map<?, ?> m && "COMING".equals(m.get("kind"))
					? "someone came to the band: see came" : said(c)).distinct().toList());
		}
		Bridge.Learned learned = db.read(tx -> Bridge.learned(tx, cid, from, to))
				.orElse(new Bridge.Learned(List.of(), List.of(), List.of(), List.of()));
		var sections = new LinkedHashMap<String, List<String>>();
		sections.put("came", learned.came());
		sections.put("pay", pay(consequences));
		sections.put("people_met", learned.people());
		sections.put("heard_near", learned.near());
		sections.put("heard_from_afar", learned.far());
		sections.put("also", new ArrayList<>(new LinkedHashSet<>(consequences.stream()
				.filter(c -> !(c instanceof Map<?, ?> m) || !"CASH_FLOW".equals(m.get("type"))
						&& !"COMING".equals(m.get("kind")) && !"TRAVEL_ENCOUNTER_OPPORTUNITY".equals(m.get("kind")))
				.map(Digest::said).toList())));
		sections.forEach((key, lines) -> {
			if (!lines.isEmpty()) {
				out.put(key, new ArrayList<>(lines));
			}
		});
		int cut = 0;
		for (String key : List.of("also", "heard_from_afar", "heard_near", "people_met", "pay")) {
			while (Json.write(out).length() > MAX_CHARS && out.get(key) instanceof List<?> lines && !lines.isEmpty()) {
				lines.removeLast();
				cut++;
			}
		}
		if (cut > 0) {
			out.put("cut", cut + " lines" + CUT);
		}
		out.put("meta", result.get("meta"));
		return out;
	}

	/** Each cash flow that ran, as one line with what it paid in all and what went unpaid. */
	private static List<String> pay(List<?> consequences) {
		var paid = new LinkedHashMap<String, long[]>();
		for (Object c : consequences) {
			if (c instanceof Map<?, ?> m && "CASH_FLOW".equals(m.get("type"))) {
				long cp = ((Number) ((Map<?, ?>) m.get("amount")).get("total_cp")).longValue();
				long[] t = paid.computeIfAbsent(String.valueOf(m.get("name")), k -> new long[4]);
				int at = "PAID".equals(m.get("status")) ? 0 : "UNPAID".equals(m.get("status")) ? 2 : -1;
				if (at >= 0) {
					t[at]++;
					t[at + 1] += cp;
				}
			}
		}
		var out = new ArrayList<String>();
		paid.values().removeIf(t -> t[0] + t[2] == 0);
		paid.forEach((name, t) -> out.add(name + ": paid " + t[0] + " times, " + Money.format(t[1]) + " in all"
				+ (t[2] > 0 ? "; unpaid " + t[2] + " times, " + Money.format(t[3]) + " short in all" : "")));
		return out;
	}

	private static String count(long n, String unit) {
		return n + " " + unit + (n == 1 ? "" : "s");
	}

	private static String said(Object c) {
		return c instanceof Map<?, ?> m
				? String.valueOf(m.get("text") != null ? m.get("text")
						: m.get("summary") != null ? m.get("summary") : m.get("kind") != null ? m.get("kind") : m)
				: String.valueOf(c);
	}
}
