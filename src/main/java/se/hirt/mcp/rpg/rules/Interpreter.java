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

import se.hirt.mcp.rpg.character.Origins;
import se.hirt.mcp.rpg.character.RuntimeService;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.maps.GridCombat;
import se.hirt.mcp.rpg.maps.SceneService;
import se.hirt.mcp.rpg.spatial.Geometry.Footprint;
import se.hirt.mcp.rpg.spatial.SpatialRules;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.progression.ClassFeatures;
import se.hirt.mcp.rpg.rules.EffectRecords.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The one reader of effect records (CODE-DESIGN-EFFECTS.md): it decides what the records of the
 * creatures involved do to a roll, fires the {@code on} records of an attack, and says why
 * ({@code because}) and what it could not ({@code unmodelled}). Every source of Advantage and of
 * Disadvantage counts once and bonuses add (SRD 5.2.1 "Advantage and Disadvantage").
 */
public final class Interpreter {
	public static final List<String> SIZES = List.of("TINY", "SMALL", "MEDIUM", "LARGE", "HUGE", "GARGANTUAN");

	/** One record that applied, for the game master. */
	public record Because(String source, String effect, String because) {
		public Map<String, Object> view() {
			return Map.of("source", source, "effect", effect, "because", because);
		}

		public String line() {
			return source + ": " + because;
		}
	}

	/** What the records do to one d20 roll. */
	public record Tilt(boolean advantage, boolean disadvantage, int bonus, boolean autoFail, List<Because> because) {
	}

	/**
	 * What a predicate may ask: the bearer, the other creature (the target, or the attacker of the
	 * bearer), whether they are within 5 feet, the weapon, the attack roll's mode, worn armor.
	 */
	public record Situation(Tx tx, RulesData rules, Long encounterId, Row self, Row other, boolean close,
			Set<String> weapon, Op mode, boolean armored, boolean spell, Ability ability) {
		Situation turned() {
			return new Situation(tx, rules, encounterId, other, self, close, weapon, mode, armored, spell, ability);
		}
	}

	/**
	 * A predicate's answer; {@code untold} says why it cannot be told here (then it does not hold).
	 */
	record Test(boolean holds, String why, String untold) {
		Test(boolean holds, String why) {
			this(holds, why, null);
		}
	}

	private Interpreter() {
	}

	/** A creature's sources: its stat block's traits, feats, class features and conditions. */
	public static List<Source> sources(Tx tx, RulesData rules, Row c) {
		var out = new ArrayList<Source>();
		if (RuntimeService.usesStatBlock(tx, c)) {
			rules.find(c.str("origin_content_ref")).ifPresent(
					d -> list(d.payload().get("traits")).forEach(t -> out.add(source(t, 1, "source", null))));
		}
		Origins.featRows(tx, c)
				.forEach(f -> Origins.featDefinition(rules, f).ifPresent(d -> out.add(new Source(d.name(), "",
						EffectRecords.records(d.payload().get("effects")), 1, key(d.name()), "feat"))));
		ClassFeatures.featuresOf(tx, rules, c)
				.forEach(f -> out.add(source(f, ((Number) f.get("class_level")).intValue(), "feature", null)));
		for (String condition : Combat.conditionsOf(tx, c).stream().map(Combat.Condition::name).distinct().toList()) {
			String name = condition.charAt(0) + condition.substring(1).toLowerCase();
			rules.find("srd5e:rule/" + name.toLowerCase()).ifPresent(d -> out
					.add(new Source(name, "", EffectRecords.records(d.payload().get("effects")), 1, "", "condition")));
		}
		return out;
	}

	/**
	 * A trait, an action, a class feature or a mastery property as a source of records, reported
	 * under {@code key} (by default its name in snake case).
	 */
	public static Source source(Map<?, ?> entry, int level, String role, String key) {
		String name = String.valueOf(entry.get("name"));
		return new Source(name, entry.get("text") == null ? "" : String.valueOf(entry.get("text")),
				EffectRecords.records(entry.get("effects")), level, key == null ? key(name) : key, role);
	}

	/** The name of the creature's source that carries the flag (Agile), if one does. */
	public static Optional<String> flagged(Tx tx, RulesData rules, Row c, Flag flag) {
		return sources(tx, rules, c).stream()
				.filter(src -> src.records().stream().anyMatch(r -> r instanceof HasFlag f && f.flag() == flag))
				.map(Source::name).findFirst();
	}

	/** The attacker's and the target's records on one attack roll. */
	public static Tilt attack(Situation s) {
		var t = new ArrayList<>(List.of(tilt(Target.ATTACK, null, Side.SELF, s),
				tilt(Target.ATTACK, null, Side.ATTACKERS, s.turned())));
		return merge(t);
	}

	/** The bearer's records on its own saving throw, ability check or Armor Class. */
	public static Tilt own(
		Tx tx, RulesData rules, Row c, Target target, Ability ability, boolean armored, boolean spell) {
		return tilt(target, ability, Side.SELF,
				new Situation(tx, rules, null, c, null, false, Set.of(), null, armored, spell, null));
	}

	private static Tilt tilt(Target target, Ability ability, Side side, Situation s) {
		boolean adv = false, dis = false, fail = false;
		int bonus = 0;
		var because = new ArrayList<Because>();
		for (Source src : sources(s.tx(), s.rules(), s.self())) {
			for (Rec r : src.records()) {
				if (!(r instanceof Modifier m) || m.target() != target || m.side() != side
						|| m.ability() != null && m.ability() != ability) {
					continue;
				}
				Test t = test(m.when(), s);
				if (t.untold() != null) {
					because.add(new Because(src.name(), "not applied", t.untold()));
				}
				if (!t.holds()) {
					continue;
				}
				switch (m.op()) {
				case ADV -> adv = true;
				case DIS -> dis = true;
				case AUTO_FAIL -> fail = true;
				case BONUS -> bonus += m.n();
				}
				String name = s.self().str("name");
				String who = target != Target.ATTACK ? name : side == Side.SELF ? "attacker" : "target";
				String is = !"condition".equals(src.role()) ? ""
						: who + " is " + src.name().toLowerCase() + (target == Target.ATTACK ? " (" + name + ")" : "");
				because.add(new Because(src.name(), m.op() == Op.BONUS ? "+" + m.n() : m.op().name().toLowerCase(),
						String.join(", ", java.util.stream.Stream.of(is, t.why()).filter(x -> !x.isEmpty()).toList())));
			}
		}
		return new Tilt(adv, dis, bonus, fail, because);
	}

	private static Tilt merge(List<Tilt> tilts) {
		var because = new ArrayList<Because>();
		tilts.forEach(t -> because.addAll(t.because()));
		return new Tilt(tilts.stream().anyMatch(Tilt::advantage), tilts.stream().anyMatch(Tilt::disadvantage),
				tilts.stream().mapToInt(Tilt::bonus).sum(), tilts.stream().anyMatch(Tilt::autoFail), because);
	}

	static Test test(Pred p, Situation s) {
		Tx tx = s.tx();
		return switch (p) {
		case null -> new Test(true, "");
		case AllyWithin a when s.encounterId() == null ->
			new Test(false, "", "outside an encounter: whether an ally is beside the target is the GM's to rule");
		case AllyWithin a ->
			allyWithin(s, a.feet()).map(n -> new Test(true, n + " is beside the target")).orElse(new Test(false, ""));
		case Within w -> new Test(s.close(), s.close() ? "attacker within 5 feet" : "attacker beyond 5 feet");
		case Bloodied b -> new Test(s.self().intOr("current_hp", 0) * 2 <= RuntimeService.effectiveMaxHp(tx, s.self()),
				s.self().str("name") + " is Bloodied");
		case WeaponHas w -> new Test(s.weapon().contains(w.property()), "");
		case RollHas r ->
			new Test(r.mode() == s.mode(), r.mode() == s.mode() && r.mode() == Op.ADV ? "advantage on the attack" : "");
		case WearingArmor a -> new Test(s.armored(), "");
		case SourceIsSpell a -> new Test(s.spell(), "against a spell");
		case Charged c -> charged(s, c.feet());
		case Incapacitated i -> new Test(
				Combat.conditionsOf(tx, s.self()).stream()
						.anyMatch(c -> Combat.INCAPACITATING_CONDITIONS.contains(c.name())),
				s.self().str("name") + " is Incapacitated");
		case AttackAbility a -> new Test(a.ability() == s.ability(), "an attack with " + a.ability().name());
		case Raging r ->
			new Test(tx.count("SELECT COUNT(*) FROM active_effect WHERE character_id = ? AND stacking_key = 'RAGE'",
					s.self().id()) > 0, s.self().str("name") + " is raging");
		case TargetSizeAtMost z -> new Test(SIZES.indexOf(size(s.rules(), s.other())) <= SIZES.indexOf(z.size()), "");
		case All a -> {
			var tests = a.of().stream().map(x -> test(x, s)).toList();
			boolean no = tests.stream().anyMatch(t -> !t.holds() && t.untold() == null);
			yield new Test(tests.stream().allMatch(Test::holds),
					String.join(", ", tests.stream().map(Test::why).filter(w -> !w.isEmpty()).toList()),
					no ? null : tests.stream().map(Test::untold).filter(Objects::nonNull).findFirst().orElse(null));
		}
		case Any a -> {
			var tests = a.of().stream().map(x -> test(x, s)).toList();
			yield tests.stream().filter(Test::holds).findFirst()
					.orElse(tests.stream().filter(t -> t.untold() != null).findFirst().orElse(new Test(false, "")));
		}
		case Not n -> {
			Test t = test(n.of(), s);
			yield t.untold() != null ? t : new Test(!t.holds(), t.holds() ? "" : t.why());
		}
		};
	}

	/**
	 * The name of an ally of the bearer within the distance of the other creature, still in the
	 * fight, alive and without the Incapacitated condition; off the grid, "within 5 feet" is "in
	 * the other creature's zone".
	 */
	private static Optional<String> allyWithin(Situation s, int feet) {
		Tx tx = s.tx();
		Row encounter = tx.get("encounter", s.encounterId());
		Row self = participant(tx, s.encounterId(), s.self().id());
		Row other = participant(tx, s.encounterId(), s.other().id());
		if (self == null || other == null || Objects.equals(other.str("side"), self.str("side"))) {
			return Optional.empty();
		}
		for (Row p : tx.query(
				"SELECT * FROM encounter_participant WHERE encounter_id = ? AND side = ? AND character_id <> ? ORDER BY id",
				s.encounterId(), self.str("side"), s.self().id())) {
			boolean near = GridCombat.isGrid(encounter)
					? GridCombat.distance(tx, encounter, p.lng("character_id"), s.other().id()) <= feet * 12L
					: Objects.equals(p.str("position_zone"), other.str("position_zone"));
			Row ally = tx.get("character", p.lng("character_id"));
			if (near && "ACTIVE".equals(p.str("status")) && "ALIVE".equals(ally.str("life_state"))
					&& !Combat.hasAny(Combat.conditionsOf(tx, ally), Combat.INCAPACITATING_CONDITIONS)) {
				return Optional.of(ally.str("name"));
			}
		}
		return Optional.empty();
	}

	/**
	 * Whether the bearer's last act this round was a move of at least {@code feet} in a straight
	 * line toward the other creature (on the grid: every step brought it 5 feet closer).
	 */
	private static Test charged(Situation s, int feet) {
		Tx tx = s.tx();
		Row encounter = tx.get("encounter", s.encounterId());
		if (!GridCombat.isGrid(encounter)) {
			return new Test(false, "", "no map: whether " + s.self().str("name") + " charged is the GM's to rule");
		}
		Row last = tx.queryOne("SELECT * FROM encounter_log WHERE encounter_id = ? AND actor_character_id = ? "
				+ "ORDER BY id DESC LIMIT 1", s.encounterId(), s.self().id()).orElse(null);
		if (last == null || !"MOVE".equals(last.str("kind")) || last.lng("round") != encounter.lng("round")
				|| !(last.map("payload_json").get("from_ft") instanceof List<?> from)) {
			return new Test(false, "");
		}
		Footprint to = SceneService.footprint(GridCombat.actor(tx, encounter, s.self().id()));
		Footprint start = to
				.at(SceneService.point(((Number) from.get(0)).doubleValue(), ((Number) from.get(1)).doubleValue()));
		Footprint target = SceneService.footprint(GridCombat.actor(tx, encounter, s.other().id()));
		long moved = Math.max(Math.abs(to.origin().x() - start.origin().x()),
				Math.abs(to.origin().y() - start.origin().y()));
		boolean straight = moved == ((List<?>) last.map("payload_json").get("path_ft")).size() * 60L
				&& SpatialRules.distance(start, target) - SpatialRules.distance(to, target) == moved;
		return new Test(straight && moved >= feet * 12L,
				s.self().str("name") + " moved " + moved / 12 + " feet straight toward " + s.other().str("name"));
	}

	/** A creature's size: its stat block's, else Medium. */
	public static String size(RulesData rules, Row c) {
		return c.isNull("origin_content_ref") ? "MEDIUM" : rules.find(c.str("origin_content_ref"))
				.map(d -> String.valueOf(d.payload().getOrDefault("size", "MEDIUM")).toUpperCase()).orElse("MEDIUM");
	}

	static Row participant(Tx tx, long encounterId, long characterId) {
		return tx.queryOne("SELECT * FROM encounter_participant WHERE encounter_id = ? AND character_id = ?",
				encounterId, characterId).orElse(null);
	}

	/** Where a source's results are reported: "Sneak Attack" is {@code sneak_attack}. */
	private static String key(String name) {
		return name.toLowerCase().replaceAll("[^a-z0-9]+", "_");
	}

	@SuppressWarnings("unchecked")
	public static List<Map<String, Object>> list(Object o) {
		return o instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
	}
}
