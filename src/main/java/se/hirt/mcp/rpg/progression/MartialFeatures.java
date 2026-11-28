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
package se.hirt.mcp.rpg.progression;

import se.hirt.mcp.rpg.character.CharacterService;
import se.hirt.mcp.rpg.character.Origins;
import se.hirt.mcp.rpg.character.RuntimeService;
import se.hirt.mcp.rpg.content.ContentService;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.dice.Roll;
import se.hirt.mcp.rpg.dice.RollService;
import se.hirt.mcp.rpg.inventory.MagicItems;
import se.hirt.mcp.rpg.magic.SpellService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.protocol.Violation;
import se.hirt.mcp.rpg.rules.Ability;
import se.hirt.mcp.rpg.rules.Effects;
import se.hirt.mcp.rpg.rules.Rules;
import se.hirt.mcp.rpg.rules.Training;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The martial class features the engine applies (SRD 5.2.1 "Classes"): the Fighting Style feat a
 * class grants, the weapon kinds whose mastery property a character uses, Unarmored Defense and
 * Second Wind. Their numbers live in the class definition's feature mechanics.
 */
public final class MartialFeatures {
	/** The source recorded on a Fighting Style feat granted by the class feature. */
	public static final String STYLE_SOURCE = "fighting_style";

	private MartialFeatures() {
	}

	/** The Fighting Style feat named for a class level that has the Fighting Style feature. */
	public static RulesData.Definition fightingStyle(
		RulesData rules, RulesData.Definition cls, int classLevel, Object value, String field) {
		ClassFeatures.mechanicAt(cls, classLevel, "FIGHTING_STYLE").orElseThrow(() -> refused(field, "NOT_AVAILABLE",
				cls.name() + " has no Fighting Style feature at level " + classLevel + "."));
		return rules.resolve("FEAT", String.valueOf(value))
				.filter(d -> "FIGHTING_STYLE".equals(d.payload().get("category")))
				.orElseThrow(() -> refused(field, "WRONG_CATEGORY",
						"'" + value + "' is not a Fighting Style feat; see character_draft:CHOICES FEAT."));
	}

	/**
	 * Whether a level-up may set the style: none chosen yet, or the class may replace it (Fighter).
	 */
	public static boolean styleOpen(Tx tx, Row c, RulesData.Definition cls, int classLevel) {
		return styleRow(tx, c).isEmpty() || ClassFeatures.mechanicAt(cls, classLevel, "FIGHTING_STYLE")
				.map(m -> Boolean.TRUE.equals(m.spec().get("replace_on_level_up"))).orElse(false);
	}

	public static void grantFightingStyle(Tx tx, RulesData rules, Row c, RulesData.Definition feat) {
		styleRow(tx, c).ifPresent(r -> tx.delete("character_trait", r.id()));
		Origins.grantFeat(tx, rules, c, feat, STYLE_SOURCE, Map.of());
	}

	/**
	 * The weapon kinds named for Weapon Mastery: exactly the feature's count at the class level,
	 * each a weapon with a mastery property the character is proficient with (and a Melee weapon
	 * where the class says so). A level-up may name them only where the count rises.
	 */
	public static List<String> masteryChoice(
		Tx tx, RulesData rules, Row c, RulesData.Definition cls, int classLevel, Object value, boolean levelUp) {
		ClassFeatures.Mechanic feature = ClassFeatures.mechanicAt(cls, classLevel, "WEAPON_MASTERY")
				.orElseThrow(() -> refused("weapon_mastery", "NOT_AVAILABLE",
						cls.name() + " has no Weapon Mastery feature at level " + classLevel + "."));
		int count = ClassFeatures.atLevel((Map<?, ?>) feature.spec().get("count"), classLevel);
		if (levelUp && masteryRows(tx, c).size() >= count) {
			throw refused("weapon_mastery", "NOT_AVAILABLE", "Level " + classLevel
					+ " adds no Weapon Mastery choice; the weapon kinds change after a Long Rest (GM-adjudicated).");
		}
		if (!(value instanceof List<?> list)) {
			throw RpgException.invalidArgument("weapon_mastery must be a list of weapon names.");
		}
		boolean meleeOnly = Boolean.TRUE.equals(feature.spec().get("melee_only"));
		var ids = new ArrayList<String>();
		for (Object o : list) {
			RulesData.Definition w = rules.resolve("ITEM", String.valueOf(o))
					.filter(d -> d.payload().get("mastery") != null).orElseThrow(() -> refused("weapon_mastery",
							"NOT_A_WEAPON", "'" + o + "' is not a weapon with a mastery property."));
			if (meleeOnly && !String.valueOf(w.payload().get("category")).endsWith("MELEE")
					|| !Training.proficientWithWeapon(tx, rules, c, w.payload())) {
				throw refused("weapon_mastery", "NOT_ALLOWED", cls.name() + " Weapon Mastery does not cover the "
						+ w.name() + (meleeOnly ? " (Melee weapons only)." : " (a weapon you are proficient with)."));
			}
			if (!ids.contains(w.id())) {
				ids.add(w.id());
			}
		}
		if (ids.size() != count) {
			throw refused("weapon_mastery", "COUNT", cls.name() + " has the mastery of exactly " + count
					+ " kinds of weapons at level " + classLevel + "; got " + ids.size() + ".");
		}
		return ids;
	}

	public static void setMasteries(Tx tx, Row c, List<String> weaponIds) {
		masteryRows(tx, c).forEach(r -> tx.delete("character_trait", r.id()));
		weaponIds.forEach(id -> Origins.insertTrait(tx, c.id(), "MASTERY", id, null));
	}

	/** A draft that changes class loses the old class's choices. */
	public static void clearChoices(Tx tx, Row c) {
		masteryRows(tx, c).forEach(r -> tx.delete("character_trait", r.id()));
		styleRow(tx, c).ifPresent(r -> tx.delete("character_trait", r.id()));
	}

	/** The sheet's record of the choices, with what is still owed. */
	public static Map<String, Object> sheet(Tx tx, RulesData rules, Row c) {
		var m = new LinkedHashMap<String, Object>();
		ClassFeatures.mechanic(tx, rules, c, "FIGHTING_STYLE")
				.ifPresent(x -> m.put("fighting_style", styleRow(tx, c).flatMap(r -> Origins.featDefinition(rules, r))
						.map(RulesData.Definition::name).orElse("not chosen: pass fighting_style")));
		ClassFeatures.mechanic(tx, rules, c, "WEAPON_MASTERY").ifPresent(x -> {
			int count = ClassFeatures.atLevel((Map<?, ?>) x.spec().get("count"), x.classLevel());
			List<String> weapons = masteryRows(tx, c).stream().map(r -> rules.find(r.str("content_ref")))
					.flatMap(Optional::stream).map(d -> d.name() + " (" + d.payload().get("mastery") + ")").toList();
			m.put("weapon_mastery", weapons);
			if (weapons.size() < count) {
				m.put("weapon_mastery_owed", count - weapons.size());
			}
		});
		return m;
	}

	/**
	 * The mastery property usable with this weapon, with the attack's ability modifier, or null.
	 */
	public static Map<String, Object> mastery(Tx tx, Row c, ContentService.Item item, int abilityModifier) {
		Map<String, Object> magic = MagicItems.magic(item.payload());
		String kind = magic != null && magic.get("base_ref") != null ? String.valueOf(magic.get("base_ref"))
				: item.contentRef();
		boolean mastered = tx.count(
				"SELECT COUNT(*) FROM character_trait WHERE character_id = ? AND kind = 'MASTERY' AND content_ref = ?",
				c.id(), kind) > 0;
		return mastered && item.payload().get("mastery") != null
				? Map.of("property", String.valueOf(item.payload().get("mastery")), "ability_modifier", abilityModifier)
				: null;
	}

	/**
	 * Topple (SRD 5.2.1 "Mastery Properties"): on a hit, a Constitution saving throw against 8 plus
	 * the attack's ability modifier and Proficiency Bonus, or the Prone condition.
	 */
	public static Optional<Map<String, Object>> topple(
		Tx tx, RulesData rules, RollService roller, long campaignId, Row actor, Row target,
		Map<String, Object> mastery) {
		if (!"topple".equals(mastery.get("property"))) {
			return Optional.empty();
		}
		int dc = 8 + ((Number) mastery.get("ability_modifier")).intValue()
				+ RuntimeService.proficiencyBonus(tx, rules, actor);
		int bonus = SpellService.saveBonus(tx, rules, target, Ability.CON)
				+ Effects.modifiers(tx, rules, target.id()).saveBonus;
		Roll roll = roller.roll("1d20" + (bonus >= 0 ? "+" + bonus : Integer.toString(bonus)));
		CharacterService.recordRoll(tx, campaignId, "CON save vs Topple " + Ref.of(Ref.CHARACTER, target.id()), roll);
		boolean saved = roll.total() >= dc;
		boolean prone = tx.count("SELECT COUNT(*) FROM active_effect WHERE character_id = ? AND condition_ref = ?",
				target.id(), RuntimeService.conditionRef("PRONE")) > 0;
		if (!saved && !prone) {
			RuntimeService.addCondition(tx, campaignId, target.id(), "PRONE", null, "toppled by " + actor.str("name"),
					"MECHANICAL_CONSEQUENCE", actor.id());
		}
		return Optional.of(Map.of("property", "topple", "save_dc", dc, "save", roll.toMap(), "saved", saved));
	}

	/**
	 * Unarmored Defense's base, 10 plus the feature's ability modifier (Dexterity is added by the
	 * Armor Class formula), or null without the feature or with a Shield the feature excludes.
	 */
	public static Integer unarmoredBase(Tx tx, RulesData rules, Row c, boolean shield) {
		return ClassFeatures.mechanic(tx, rules, c, "UNARMORED_DEFENSE")
				.filter(m -> !shield || Boolean.TRUE.equals(m.spec().get("shield_allowed")))
				.map(m -> 10
						+ Rules.modifier(c.intOr(Ability.parse(String.valueOf(m.spec().get("ability"))).column(), 10)))
				.orElse(null);
	}

	/**
	 * Second Wind (SRD 5.2.1 "Fighter"): each use spent regains 1d10 plus the Fighter level in Hit
	 * Points. Tactical Mind spends the same use without healing ({@code heal: false}).
	 */
	public static Optional<Map<String, Object>> secondWind(
		Tx tx, RulesData rules, RollService roller, long campaignId, Row c, String ref, int uses) {
		for (Map<String, Object> f : ClassFeatures.featuresOf(tx, rules, c)) {
			if (f.get("resource") instanceof Map<?, ?> r && ref.equals(r.get("ref"))
					&& f.get("mechanic") instanceof Map<?, ?> m && "SECOND_WIND".equals(m.get("kind"))) {
				int total = 0;
				var rolls = new ArrayList<Map<String, Object>>();
				for (int i = 0; i < uses; i++) {
					Roll roll = roller.roll(m.get("dice") + "+" + f.get("class_level"));
					CharacterService.recordRoll(tx, campaignId, "Second Wind " + Ref.of(Ref.CHARACTER, c.id()), roll);
					total += roll.total();
					rolls.add(roll.toMap());
				}
				var out = new LinkedHashMap<String, Object>(
						RuntimeService.heal(tx, tx.get("character", c.id()), total, String.valueOf(f.get("name"))));
				out.put("rolls", rolls);
				return Optional.of(out);
			}
		}
		return Optional.empty();
	}

	/** A number a feat adds: armored_ac_bonus (Defense), ranged_attack_bonus (Archery). */
	public static int featBonus(Tx tx, RulesData rules, Row c, String key) {
		return Origins.featRows(tx, c).stream().mapToInt(f -> Origins.featDefinition(rules, f)
				.map(d -> d.payload().get(key) instanceof Number n ? n.intValue() : 0).orElse(0)).sum();
	}

	private static Optional<Row> styleRow(Tx tx, Row c) {
		return Origins.featRows(tx, c).stream().filter(f -> STYLE_SOURCE.equals(Origins.sourceOf(f))).findFirst();
	}

	private static List<Row> masteryRows(Tx tx, Row c) {
		return tx.query("SELECT * FROM character_trait WHERE character_id = ? AND kind = 'MASTERY' ORDER BY id",
				c.id());
	}

	private static RpgException refused(String field, String code, String message) {
		return RpgException.validation(List.of(new Violation(field, code, message)));
	}
}
