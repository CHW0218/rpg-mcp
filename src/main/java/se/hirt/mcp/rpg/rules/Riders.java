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

import se.hirt.mcp.rpg.character.CharacterService;
import se.hirt.mcp.rpg.character.RuntimeService;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.dice.Roll;
import se.hirt.mcp.rpg.dice.RollService;
import se.hirt.mcp.rpg.magic.SpellService;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.EffectRecords.*;
import se.hirt.mcp.rpg.rules.Interpreter.Because;
import se.hirt.mcp.rpg.rules.Interpreter.Situation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The {@code on} records of an attack (CODE-DESIGN-EFFECTS.md §2): attack riders, Sneak Attack,
 * Graze, Topple. Their damage is rolled with the hit's; saving throws and conditions land after it,
 * on a target still alive.
 */
public final class Riders {

	/** The attack the records fire on. */
	public record Strike(long campaignId, int abilityModifier, String damageType, boolean critical, boolean push) {
	}

	/** One record that fired, with the damage it rolled, what is left to land and its report. */
	public record Fired(Source source, List<Combat.RolledDamage> damage, List<Effect> rest, Map<String, Object> report,
			List<String> effects, String why) {
		public Because because() {
			return new Because(source.name(), String.join(", ", effects), why.isEmpty() ? "it hit" : why);
		}
	}

	private static final int FEET_PER_SQUARE = 5;

	private Riders() {
	}

	/** Pushes square by square, stopping at the first square refused (a wall, a creature). */
	private static int pushed(Situation s, int feet) {
		Row encounter = s.encounterId() == null ? null : s.tx().get("encounter", s.encounterId());
		int squares = 0;
		while (encounter != null && se.hirt.mcp.rpg.maps.GridCombat.isGrid(encounter)
				&& squares < feet / FEET_PER_SQUARE
				&& se.hirt.mcp.rpg.maps.GridCombat.pushAway(s.tx(), encounter, s.self().id(), s.other().id())) {
			squares++;
		}
		return squares;
	}

	/**
	 * Fires the records of these sources for the event; a once-per-turn record is spent here. A
	 * record whose condition cannot be told here goes to {@code untold} with its text and why.
	 */
	public static List<Fired> fire(
		Situation s, Strike k, RollService roller, List<Source> sources, Event event, List<String> untold) {
		var out = new ArrayList<Fired>();
		for (Source src : sources) {
			for (Rec r : src.records()) {
				if (!(r instanceof On on) || on.event() != event) {
					continue;
				}
				Interpreter.Test t = Interpreter.test(on.when(), s);
				if (t.untold() != null) {
					untold.add(s.self().str("name") + ", " + src.name() + ": " + src.text() + " (" + t.untold() + ")");
				}
				if (!t.holds() || on.oncePerTurn() && !spend(s, src.name())) {
					continue;
				}
				var report = new LinkedHashMap<String, Object>();
				report.put(src.role(), src.name());
				var fired = new Fired(src, new ArrayList<>(), new ArrayList<>(), report, new ArrayList<>(), t.why());
				for (Effect e : on.effects()) {
					if (e instanceof Damage d) {
						fired.damage().add(damage(d, fired, s, k, roller));
					} else {
						fired.rest().add(e);
					}
				}
				if (!t.why().isEmpty()) {
					report.put("qualified_by", t.why());
				}
				out.add(fired);
			}
		}
		return out;
	}

	/**
	 * Lands what a fired record does after its damage: saving throws, conditions, and a status when
	 * the hit dealt damage (SRD 5.2.1 "Slow": "If you hit a creature ... and deal damage").
	 */
	public static void land(Fired f, Situation s, Strike k, RollService roller, boolean dealt) {
		for (Effect e : f.rest()) {
			switch (e) {
			case Save sv -> save(sv, f, s, k, roller);
			case Condition c -> condition(c, f, s, k);
			case Status st when !dealt -> f.effects().add("no damage dealt, no " + st.name());
			case Status st -> {
				// One of a name at a time: a second Slow replaces the first (SRD 5.2.1 "Slow").
				Effects.add(s.tx(), k.campaignId(), s.other().id(), s.self().id(), null,
						s.self().str("name") + "'s " + f.source().name(), null, Map.of("speed_bonus", st.speed()),
						untilSourceTurn(s), null, st.name(), "MECHANICAL_CONSEQUENCE");
				f.effects().add("Speed " + st.speed() + " ft until the start of " + s.self().str("name") + "'s turn");
			}
			case Damage d -> throw new IllegalStateException("damage is rolled when the record fires");
			case Push p when !k.push() -> f.effects().add("not pushed: the attack did not ask (push: true)");
			case Push p -> f.effects().add("pushed " + FEET_PER_SQUARE * pushed(s, p.feet()) + " ft");
			}
		}
	}

	/**
	 * The text of every trait of the two creatures, and of the attack, that no record carries: the
	 * game master rules on it knowingly (design §3).
	 */
	public static List<String> unmodelled(Tx tx, RulesData rules, Row actor, Row target, List<Source> attack) {
		var out = new ArrayList<String>();
		for (Row c : List.of(actor, target)) {
			for (Source src : Interpreter.sources(tx, rules, c)) {
				if ("source".equals(src.role()) && src.records().isEmpty()) {
					out.add(c.str("name") + ", " + src.name() + ": " + src.text());
				}
			}
		}
		for (Source src : attack) {
			if (src.records().isEmpty() && !src.text().isBlank()) {
				out.add(actor.str("name") + ", " + src.name() + ": " + src.text());
			}
		}
		return out;
	}

	private static Combat.RolledDamage damage(Damage d, Fired f, Situation s, Strike k, RollService roller) {
		String dice = d.dice().floorEntry(f.source().level()).getValue();
		String type = "weapon".equals(d.type()) ? k.damageType() : d.type();
		Roll roll;
		if ("mod".equals(dice)) {
			roll = roller.roll(Integer.toString(Math.max(0, k.abilityModifier())));
		} else {
			dice = k.critical() ? Combat.critical(dice) : dice;
			roll = roller.roll(dice);
			CharacterService.recordRoll(s.tx(), k.campaignId(), f.source().name().toLowerCase() + " " + dice, roll);
			f.report().put("dice", dice);
		}
		int amount = Math.max(0, roll.total());
		f.report().put("damage", amount);
		f.report().put("type", type);
		f.effects().add(amount + " " + type + " damage");
		return new Combat.RolledDamage(type, roll, amount);
	}

	private static void save(Save sv, Fired f, Situation s, Strike k, RollService roller) {
		Tx tx = s.tx();
		Row target = s.other();
		int dc = sv.dc() != null ? sv.dc()
				: 8 + k.abilityModifier() + RuntimeService.proficiencyBonus(tx, s.rules(), s.self());
		Combat.D20Factors factors = Combat.d20TestFactors(tx, s.rules(), target, true, sv.ability().name(), false);
		boolean saved = false;
		if (!factors.autoFail()) {
			Effects.Modifiers mods = Effects.modifiers(tx, s.rules(), target.id());
			int bonus = SpellService.saveBonus(tx, s.rules(), target, sv.ability()) + mods.saveBonus;
			Roll roll = roller.roll(factors.form() + (bonus >= 0 ? "+" + bonus : Integer.toString(bonus)));
			CharacterService.recordRoll(tx, k.campaignId(),
					sv.ability().name() + " save vs " + f.source().name() + " " + Ref.of(Ref.CHARACTER, target.id()),
					roll);
			int total = roll.total();
			for (String bd : mods.saveBonusDice) {
				total += roller.roll(bd).total();
			}
			saved = total >= dc;
			f.report().put("save", roll.toMap());
		}
		f.report().put("ability", sv.ability().name());
		f.report().put("save_dc", dc);
		f.report().put("saved", saved);
		f.effects().add(sv.ability().name() + " save DC " + dc + (saved ? " made" : " failed")
				+ (factors.autoFail() ? " automatically" : ""));
		if (!saved) {
			sv.onFail().forEach(c -> condition(c, f, s, k));
		}
	}

	private static void condition(Condition c, Fired f, Situation s, Strike k) {
		Row target = s.other();
		String size = Interpreter.size(s.rules(), target);
		Optional<String> refused = c.maxSize() != null
				&& Interpreter.SIZES.indexOf(size) > Interpreter.SIZES.indexOf(c.maxSize())
						? Optional.of(target.str("name") + " is too large (" + size.toLowerCase() + ")")
						: Combat.has(Combat.conditionsOf(s.tx(), target), c.name())
								? Optional.of(target.str("name") + " already has it")
								: RuntimeService.conditionImmunity(s.tx(), s.rules(), target, c.name());
		f.report().put("condition", c.name());
		f.report().put("applied", refused.isEmpty());
		refused.ifPresent(r -> f.report().put("reason", r));
		if (refused.isEmpty()) {
			RuntimeService.addCondition(s.tx(), k.campaignId(), target.id(), c.name(),
					c.untilSourceTurn() ? untilSourceTurn(s) : null,
					s.self().str("name") + "'s " + f.source().name()
							+ (c.escapeDc() == null ? "" : " (escape DC " + c.escapeDc() + ")"),
					"MECHANICAL_CONSEQUENCE", s.self().id());
		}
		f.effects().add(c.name().toLowerCase() + (refused.isEmpty() ? "" : " refused: " + refused.get()));
	}

	/** A duration that ends at the start of the source's next turn (Effects.expireAtTurnStart). */
	private static Map<String, Object> untilSourceTurn(Situation s) {
		return Map.of("kind", "UNTIL", "until", "START_OF_TURN", "encounter", s.encounterId(), "participant",
				Interpreter.participant(s.tx(), s.encounterId(), s.self().id()).id(), "label",
				"until the start of " + s.self().str("name") + "'s next turn");
	}

	/** Spends a once-per-turn source for this turn; false when it is already spent (design §2). */
	private static boolean spend(Situation s, String name) {
		Tx tx = s.tx();
		Row encounter = tx.get("encounter", s.encounterId());
		Row p = Interpreter.participant(tx, s.encounterId(), s.self().id());
		String turn = encounter.lng("turn_participant_id") + ":" + encounter.lng("round");
		Map<String, Object> flags = p.isNull("once_per_turn_json") ? new LinkedHashMap<>()
				: new LinkedHashMap<>(p.map("once_per_turn_json"));
		if (turn.equals(flags.get(name))) {
			return false;
		}
		flags.put(name, turn);
		tx.update("encounter_participant", p.id(), Map.of("once_per_turn_json", Json.write(flags)));
		return true;
	}
}
