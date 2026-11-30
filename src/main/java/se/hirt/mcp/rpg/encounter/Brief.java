package se.hirt.mcp.rpg.encounter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import se.hirt.mcp.rpg.protocol.RpgException;

/**
 * What an action returns (Lore CODE-DESIGN-POLISH 3): what happened, one line for each actor who
 * acted or was touched, whose turn is next; the whole encounter stays with encounter:STATE. And a
 * side's round as one call: each listed turn in order while it is that actor's.
 */
public final class Brief {
	/** Read back far enough to hold every line a round of turns logs. */
	private static final int LOG = 100;
	/**
	 * What the engine's result carries that the brief says in lines, and the arithmetic of a blow.
	 */
	private static final List<String> SAID = List.of("state", "next_turn", "round", "encounter_revision", "steps",
			"summary", "attack_roll", "breakdown", "awaiting_player_input", "awaiting_gm");

	private Brief() {
	}

	/** The encounter as it stood before the call, for {@link #of}. */
	public static Map<String, Object> before(EncounterService s, String campaign, String encounter) {
		return s.encounterState(campaign, encounter, LOG, "PLAYER");
	}

	/**
	 * Each turn {actor, action | steps} in order, ending each, while the encounter is that actor's;
	 * the first that is not, and those after it, are not taken.
	 */
	public static Map<String, Object> round(
		EncounterService s, String op, String campaign, String encounter, List<Map<String, Object>> turns) {
		var out = new LinkedHashMap<String, Object>();
		for (int i = 0; i < turns.size(); i++) {
			Map<String, Object> t = turns.get(i);
			Object actor = t.get("actor");
			Map<?, ?> now = (Map<?, ?>) before(s, campaign, encounter).get("turn");
			if (now == null || !Objects.equals(now.get("character"), actor)
					|| !out.isEmpty() && (out.containsKey("pending_choices") || out.containsKey("steps_not_taken"))) {
				out.put("turns_not_taken", turns.subList(i, turns.size()));
				out.put("why", now == null ? "no one's turn is open" : "it is " + now.get("name") + "'s turn");
				break;
			}
			Object steps = t.get("steps") != null ? t.get("steps")
					: t.get("action") == null ? null : List.of(t.get("action"));
			if (!(actor instanceof String a) || !(steps instanceof List<?> list)) {
				throw RpgException.invalidArgument("Each of turns is {actor, action} or {actor, steps}.");
			}
			@SuppressWarnings("unchecked")
			List<Map<String, Object>> taken = (List<Map<String, Object>>) list;
			out.putAll(s.turn(op + "@" + (i + 1), campaign, encounter, a, taken, true));
		}
		return out;
	}

	/** The action's own result without the encounter, and the lines of what changed. */
	public static Map<String, Object> of(
		EncounterService s, String campaign, Map<String, Object> before, Map<String, Object> done) {
		Map<String, Object> after = before(s, campaign, String.valueOf(before.get("encounter")));
		var m = new LinkedHashMap<String, Object>(done);
		m.keySet().removeAll(SAID);
		m.values().removeIf(v -> v instanceof Number);
		long seen = logged(before).stream().mapToLong(l -> ((Number) l.get("log_id")).longValue()).max().orElse(0);
		m.put("happened", logged(after).reversed().stream().filter(l -> ((Number) l.get("log_id")).longValue() > seen)
				.map(l -> l.get("summary")).toList());
		List<Map<?, ?>> was = participants(before);
		var lines = new ArrayList<String>();
		for (Map<?, ?> p : participants(after)) {
			Map<?, ?> old = was.stream().filter(o -> o.get("character").equals(p.get("character"))).findFirst()
					.orElse(Map.of());
			if (!line(old).equals(line(p)) || p.get("character").equals(done.get("actor"))) {
				lines.add(line(p));
			}
		}
		m.put("actors", lines);
		Map<?, ?> turn = (Map<?, ?>) after.get("turn");
		m.put("next",
				turn == null ? "no turn is open: " + after.get("status")
						: "round " + after.get("round") + ", " + turn.get("name") + "'s turn ("
								+ ("PLAYER".equals(turn.get("controller")) ? "the player's to say" : "yours to run")
								+ ")");
		return m;
	}

	/** "Boar (boars): 10 of 13 HP, prone". */
	private static String line(Map<?, ?> p) {
		if (p.isEmpty()) {
			return "";
		}
		Map<?, ?> hp = (Map<?, ?>) p.get("hp");
		var out = new StringBuilder(
				p.get("name") + " (" + p.get("side") + "): " + hp.get("current") + " of " + hp.get("max") + " HP");
		if (hp.get("temp") instanceof Number t && t.intValue() > 0) {
			out.append(" and ").append(t).append(" temporary");
		}
		((List<?>) p.get("conditions")).stream().map(c -> (Map<?, ?>) c).forEach(
				c -> out.append(", ").append(c.get("condition") != null ? c.get("condition") : c.get("source")));
		if (!"ALIVE".equals(p.get("life_state"))) {
			out.append(", ").append(String.valueOf(p.get("life_state")).toLowerCase());
		}
		return out.toString();
	}

	private static List<Map<?, ?>> participants(Map<String, Object> state) {
		return ((List<?>) state.get("participants")).stream().<Map<?, ?>> map(p -> (Map<?, ?>) p).toList();
	}

	private static List<Map<?, ?>> logged(Map<String, Object> state) {
		return ((List<?>) state.get("recent_log")).stream().<Map<?, ?>> map(p -> (Map<?, ?>) p).toList();
	}
}
