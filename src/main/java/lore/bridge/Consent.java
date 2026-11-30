package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.dice.RollService;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.rules.CheckService;

/**
 * Whether someone a deed needs agrees to it (code design kernel, A3 step 1; INTERACTION.md 14 item
 * 2): the SRD 5.2.1 Influence action. The world gives what the request touches of their wants, the
 * rules of their nature that bear on it, their attitude and the limits nothing moves, and which way
 * these lean; the game master judges; a hesitant one is a check, and a failure bars the same urging
 * for a day.
 */
final class Consent {
	/** The difficulty of an Influence check, unless the one urged is cleverer (SRD 5.2.1). */
	static final int DC = 15;
	/** Regard at which a realm's people are Friendly, and at or below which they are Hostile. */
	static final int FRIENDLY_AT = 10, HOSTILE_AT = -10;
	static final String SKILL = "Persuasion";

	enum Lean {
		WILLING, HESITANT, UNWILLING
	}

	enum Attitude {
		FRIENDLY, INDIFFERENT, HOSTILE;

		/**
		 * From the realm's regard, and Friendly where the band is known by name and not ill thought
		 * of.
		 */
		static Attitude of(int regard, boolean named) {
			return regard <= HOSTILE_AT ? HOSTILE
					: regard >= FRIENDLY_AT || named && regard >= 0 ? FRIENDLY : INDIFFERENT;
		}
	}

	/** What the judgment rests on, in words. */
	record Grounds(List<String> serves, List<String> worsens, List<String> rules, Attitude attitude,
			List<String> limits) {
		static Grounds of(Attitude attitude) {
			return new Grounds(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), attitude, new ArrayList<>());
		}

		Lean leans() {
			return !limits.isEmpty() || serves.isEmpty() && attitude == Attitude.HOSTILE ? Lean.UNWILLING
					: worsens.isEmpty() && !serves.isEmpty() && attitude != Attitude.HOSTILE ? Lean.WILLING
							: Lean.HESITANT;
		}

		/** A limit makes any judgment unwilling; with no want served, at best hesitant. */
		Lean floor(Lean judged) {
			return !limits.isEmpty() ? Lean.UNWILLING
					: judged == Lean.WILLING && serves.isEmpty() ? Lean.HESITANT : judged;
		}

		Map<String, Object> view() {
			var m = new LinkedHashMap<String, Object>();
			m.put("serves", serves);
			m.put("worsens", worsens);
			m.put("rules", rules);
			m.put("attitude", attitude.name().toLowerCase());
			m.put("limits", limits);
			m.put("leans", leans().name().toLowerCase());
			m.values().removeIf(v -> v instanceof List<?> l && l.isEmpty());
			return m;
		}
	}

	/** The judgment as it stands, the check if one was made, and whether they do it. */
	record Answer(Grounds grounds, Lean judged, Map<String, Object> check, boolean yes, String why) {
		Map<String, Object> view(List<String> wouldServe) {
			var m = new LinkedHashMap<String, Object>(grounds.view());
			m.put("judged", judged == null ? null : judged.name().toLowerCase());
			m.put("check", check);
			m.put("answer", judged == null ? null : yes ? "yes" : "no");
			m.put("why", why);
			m.put("willing_for", yes || wouldServe.isEmpty() ? null : wouldServe);
			m.values().removeIf(v -> v == null);
			return m;
		}
	}

	static final String NO = "has said no; may be asked again from ";

	private Consent() {
	}

	/**
	 * The game master's judgment {@code judged} (null: only the grounds are asked) held to the
	 * floor; a hesitant one rolls {@code skill} against 15 or their Intelligence, with Advantage
	 * when Friendly and Disadvantage when Hostile; {@code barred} names until when a failed urging
	 * stands, or null.
	 */
	static Answer urge(
		Tx tx, long cid, RulesData rules, RollService roller, Grounds g, String judged, String skill, int intelligence,
		String barred, String again) {
		if (barred != null) {
			return new Answer(g, Lean.UNWILLING, null, false, NO + barred);
		}
		if (judged == null) {
			return new Answer(g, null, null, false, null);
		}
		Lean asked = Lean.valueOf(judged.toUpperCase()), l = g.floor(asked);
		String why = l == asked ? null : !g.limits().isEmpty() ? "a limit nothing moves: " + g.limits().getFirst()
				: "no want of theirs is served: at best hesitant";
		if (l != Lean.HESITANT) {
			return new Answer(g, l, null, l == Lean.WILLING, why);
		}
		Map<String, Object> check = CheckService.check(tx, rules, roller, cid,
				se.hirt.mcp.rpg.protocol.Ref.of(se.hirt.mcp.rpg.protocol.Ref.CHARACTER, Kernel.pc(tx, cid).id()),
				"SKILL_CHECK", null, skill == null ? SKILL : skill, null, Math.max(DC, intelligence),
				g.attitude() == Attitude.FRIENDLY ? "ADVANTAGE"
						: g.attitude() == Attitude.HOSTILE ? "DISADVANTAGE" : null,
				"Influence");
		boolean won = Boolean.TRUE.equals(check.get("success"));
		var shown = new LinkedHashMap<String, Object>();
		Map<?, ?> roll = (Map<?, ?>) check.get("roll");
		shown.put("skill", check.get("skill"));
		shown.put("rolled",
				roll.get("dice") + (roll.get("dropped") == null ? "" : ", not " + roll.get("dropped")) + " on the die, "
						+ (((Number) check.get("modifier")).intValue() < 0 ? "" : "+") + check.get("modifier") + ": "
						+ check.get("total") + " against " + check.get("difficulty")
						+ (check.get("advantage") == null || "NONE".equals(check.get("advantage")) ? ""
								: ", with " + String.valueOf(check.get("advantage")).toLowerCase()));
		shown.put("success", won);
		// A refusal in words that can be spoken: "not again until" was told as a promise (POLISH 3).
		return new Answer(g, l, shown, won, won ? why : why == null ? NO + again : why + "; " + NO + again);
	}
}
