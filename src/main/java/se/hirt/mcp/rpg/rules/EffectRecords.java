/*
 * Copyright (C) 2026 Marcus Hirt
 *
 * This software is free:
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 * 1. Redistributions of source code must retain the above copyright
 *    notice, this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright
 *    notice, this list of conditions and the following disclaimer in the
 *    documentation and/or other materials provided with the distribution.
 * 3. The name of the author may not be used to endorse or promote products
 *    derived from this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE AUTHOR ``AS IS'' AND ANY EXPRESSED OR
 * IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES
 * OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 * IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY DIRECT, INDIRECT,
 * INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT
 * NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF
 * THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package se.hirt.mcp.rpg.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Effects as data (CODE-DESIGN-EFFECTS.md §2): the records a trait, rider, feature, feat, mastery
 * property or condition states in its {@code effects} list, each a one-key object naming its kind.
 * There is no expression language: the data calls only the predicates below, and a DC is either a
 * number or 8 + the attack's ability modifier + Proficiency Bonus.
 */
public final class EffectRecords {

	public enum Target {
		ATTACK, SAVE, CHECK, AC
	}

	public enum Op {
		ADV, DIS, BONUS, AUTO_FAIL
	}

	/**
	 * Whose roll a modifier changes: the bearer's own, or that of a creature attacking the bearer.
	 */
	public enum Side {
		SELF, ATTACKERS
	}

	public enum Event {
		HIT, MISS
	}

	/**
	 * Capabilities: the engine skips Opportunity Attacks against a creature that moves out of reach
	 * with {@code NO_OPPORTUNITY_ATTACKS_WHEN_LEAVING}; the rest the game master reads.
	 */
	public enum Flag {
		AMPHIBIOUS,
		SPIDER_CLIMB,
		NO_OPPORTUNITY_ATTACKS_WHEN_LEAVING,
		FLYBY,
		BREATHES_ONLY_WATER,
		AMORPHOUS,
		IMMUTABLE_FORM,
		SIEGE_MONSTER,
		ICE_WALK,
		WEB_WALKER
	}

	public sealed interface Rec permits Modifier, On, HasFlag {
	}

	public record Modifier(Target target, Ability ability, Op op, int n, Side side, Pred when) implements Rec {
	}

	public record On(Event event, Pred when, List<Effect> effects, boolean oncePerTurn) implements Rec {
	}

	public record HasFlag(Flag flag) implements Rec {
	}

	public sealed interface Effect permits Save, Condition, Damage, Status, Push {
	}

	/** A push straight away from the attacker, square by square, when the attacker asks for it. */
	public record Push(int feet) implements Effect {
	}

	/**
	 * A saving throw; a null {@code dc} is 8 + the attack's ability modifier + Proficiency Bonus.
	 */
	public record Save(Ability ability, Integer dc, List<Condition> onFail) implements Effect {
	}

	/** A condition; {@code untilSourceTurn}: it ends at the start of the source's next turn. */
	public record Condition(String name, String maxSize, Integer escapeDc, boolean untilSourceTurn) implements Effect {
	}

	/** A speed change that ends at the start of the source's next turn; one of a name at a time. */
	public record Status(String name, int speed) implements Effect {
	}

	/**
	 * Damage by the bearer's class level ({@code {1: "1d6", 3: "2d6"}}; a fixed die is level 1);
	 * {@code "mod"} is the attack's ability modifier and the type {@code "weapon"} the weapon's.
	 */
	public record Damage(TreeMap<Integer, String> dice, String type) implements Effect {
	}

	public sealed interface Pred permits AllyWithin, Within, Bloodied, WeaponHas, RollHas, WearingArmor, SourceIsSpell,
			Charged, TargetSizeAtMost, Incapacitated, Raging, AttackAbility, All, Any, Not {
	}

	/** The attack uses this ability (Strength for a Rage Damage). */
	public record AttackAbility(Ability ability) implements Pred {
	}

	/** The bearer has a condition that is or includes Incapacitated. */
	public record Incapacitated() implements Pred {
	}

	/** The bearer's Rage is active (a Rage effect from a use of the feature). */
	public record Raging() implements Pred {
	}

	public record AllyWithin(int feet) implements Pred {
	}

	/** The attacker within 5 feet of the creature attacked, as the attack decided it. */
	public record Within() implements Pred {
	}

	public record Bloodied() implements Pred {
	}

	/** {@code finesse}, or {@code ranged}: a Ranged weapon, not a thrown Melee weapon. */
	public record WeaponHas(String property) implements Pred {
	}

	/** The attack roll's resolved mode, advantage or disadvantage. */
	public record RollHas(Op mode) implements Pred {
	}

	public record WearingArmor() implements Pred {
	}

	/** The saving throw is against a spell. */
	public record SourceIsSpell() implements Pred {
	}

	/**
	 * On the grid, the bearer's last act this round was a straight move of this many feet toward
	 * the target.
	 */
	public record Charged(int feet) implements Pred {
	}

	public record TargetSizeAtMost(String size) implements Pred {
	}

	public record All(List<Pred> of) implements Pred {
	}

	public record Any(List<Pred> of) implements Pred {
	}

	public record Not(Pred of) implements Pred {
	}

	/**
	 * A named holder of records: a trait, an action, a feat, a class feature (with the class
	 * level), a condition or a mastery property; {@code key} is where its results are reported.
	 */
	public record Source(String name, String text, List<Rec> records, int level, String key, String role) {
	}

	private EffectRecords() {
	}

	/** The records of a content entry's {@code effects} list (empty when it has none). */
	public static List<Rec> records(Object effects) {
		var out = new ArrayList<Rec>();
		if (effects instanceof List<?> list) {
			list.forEach(o -> out.add(record(one(o))));
		}
		return out;
	}

	private static Rec record(Map.Entry<String, Object> e) {
		Map<?, ?> m = e.getValue() instanceof Map<?, ?> map ? map : Map.of();
		return switch (e.getKey()) {
		case "modifier" -> new Modifier(Target.valueOf(upper(m.get("target"))),
				m.get("ability") == null ? null : Ability.parse(String.valueOf(m.get("ability"))),
				Op.valueOf(upper(m.get("op"))), m.get("n") instanceof Number n ? n.intValue() : 0,
				Side.valueOf(upper(m.get("side"))), pred(m.get("when")));
		case "on" -> new On(Event.valueOf(upper(m.get("event"))), pred(m.get("when")), effects(m.get("do")),
				"once_per_turn".equals(m.get("limit")));
		case "flag" -> new HasFlag(Flag.valueOf(upper(e.getValue())));
		default -> throw new IllegalArgumentException("unknown record kind " + e.getKey());
		};
	}

	private static List<Effect> effects(Object list) {
		var out = new ArrayList<Effect>();
		for (Object o : (List<?>) list) {
			var e = one(o);
			Map<?, ?> m = (Map<?, ?>) e.getValue();
			out.add(switch (e.getKey()) {
			case "save" -> new Save(Ability.parse(String.valueOf(m.get("ability"))), dc(m.get("dc")),
					effects(m.get("on_fail")).stream().map(Condition.class::cast).toList());
			case "condition" ->
				new Condition(upper(m.get("name")), m.get("max_size") == null ? null : upper(m.get("max_size")),
						m.get("escape_dc") instanceof Number n ? n.intValue() : null, untilSourceTurn(m.get("until")));
			case "status" -> {
				if (!untilSourceTurn(m.get("until"))) {
					throw new IllegalArgumentException("a status ends at source_turn_start");
				}
				yield new Status(String.valueOf(m.get("name")), ((Number) m.get("speed")).intValue());
			}
			case "damage" -> new Damage(dice(m.get("dice")), String.valueOf(m.get("type")));
			case "push" -> new Push(((Number) m.get("feet")).intValue());
			default -> throw new IllegalArgumentException("unknown effect " + e.getKey());
			});
		}
		return out;
	}

	/** The two DC forms the rules use: a number, or {@code "8+mod+pb"} (null). */
	private static Integer dc(Object dc) {
		if (dc instanceof Number n) {
			return n.intValue();
		}
		if (!"8+mod+pb".equals(dc)) {
			throw new IllegalArgumentException("a DC is a number or 8+mod+pb: " + dc);
		}
		return null;
	}

	/** The one turn bound a record states: the start of the source's next turn. */
	private static boolean untilSourceTurn(Object until) {
		if (until != null && !"source_turn_start".equals(until)) {
			throw new IllegalArgumentException("until is source_turn_start: " + until);
		}
		return until != null;
	}

	private static TreeMap<Integer, String> dice(Object dice) {
		var out = new TreeMap<Integer, String>();
		if (dice instanceof Map<?, ?> byLevel) {
			byLevel.forEach((level, d) -> out.put(Integer.parseInt(String.valueOf(level)), String.valueOf(d)));
		} else {
			out.put(1, String.valueOf(dice));
		}
		return out;
	}

	private static Pred pred(Object o) {
		if (o == null) {
			return null;
		}
		var e = one(o);
		Object v = e.getValue();
		return switch (e.getKey()) {
		case "ally_within" -> new AllyWithin(((Number) v).intValue());
		case "within" -> {
			if (((Number) v).intValue() != 5) {
				throw new IllegalArgumentException("within: only 5 feet is decided by an attack");
			}
			yield new Within();
		}
		case "bloodied" -> new Bloodied();
		case "weapon_has" -> new WeaponHas(String.valueOf(v));
		case "roll" -> new RollHas(Op.valueOf(upper(v)));
		case "wearing_armor" -> new WearingArmor();
		case "source_is_spell" -> new SourceIsSpell();
		case "charged" -> new Charged(((Number) v).intValue());
		case "target_size_at_most" -> new TargetSizeAtMost(upper(v));
		case "incapacitated" -> new Incapacitated();
		case "raging" -> new Raging();
		case "attack_ability" -> new AttackAbility(Ability.parse(String.valueOf(v)));
		case "all" -> new All(((List<?>) v).stream().map(EffectRecords::pred).toList());
		case "any" -> new Any(((List<?>) v).stream().map(EffectRecords::pred).toList());
		case "not" -> new Not(pred(v));
		default -> throw new IllegalArgumentException("unknown predicate " + e.getKey());
		};
	}

	@SuppressWarnings("unchecked")
	private static Map.Entry<String, Object> one(Object o) {
		Map<String, Object> m = (Map<String, Object>) o;
		if (m.size() != 1) {
			throw new IllegalArgumentException("a record is an object with one key: " + m);
		}
		return m.entrySet().iterator().next();
	}

	private static String upper(Object o) {
		return String.valueOf(o).toUpperCase();
	}
}
