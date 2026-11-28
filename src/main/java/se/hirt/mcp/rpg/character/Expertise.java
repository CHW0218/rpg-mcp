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
package se.hirt.mcp.rpg.character;

import se.hirt.mcp.rpg.choice.Decision;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.protocol.Violation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Expertise: "your Proficiency Bonus is doubled for that check" (SRD 5.2.1 Rules Glossary
 * "Expertise"), chosen at creation (Rogue 1) or a level-up (Bard 2, Ranger 2 Deft Explorer, Wizard
 * 2 Scholar). It is held as {@code expertise: true} on the skill's proficiency row.
 */
public final class Expertise {

	/** Expertise a class level grants: how many skills, and from which (empty: any proficient). */
	private record Grant(int level, int count, List<String> skills) {
	}

	private static final Map<String, Grant> GRANTS = Map.of("srd5e:class/rogue", new Grant(1, 2, List.of()),
			"srd5e:class/bard", new Grant(2, 2, List.of()), "srd5e:class/ranger", new Grant(2, 1, List.of()),
			"srd5e:class/wizard",
			new Grant(2, 1, Stream.of("arcana", "history", "investigation", "medicine", "nature", "religion")
					.map(n -> "srd5e:skill/" + n).toList()));
	private static final String KEY = "expertise";
	private static final int DOUBLED = 2;

	private Expertise() {
	}

	/** How many times the Proficiency Bonus applies to a check with this skill: 0, 1 or 2. */
	public static int proficiencies(Tx tx, long characterId, String skillId) {
		return tx
				.queryOne("SELECT * FROM character_trait WHERE character_id = ? AND kind = 'SKILL' AND content_ref = ?",
						characterId, skillId)
				.map(t -> has(t) ? DOUBLED : 1).orElse(0);
	}

	/** The Expertise a class gains at exactly this level, if any. */
	public static Optional<String> due(RulesData.Definition cls, int level) {
		return Optional.ofNullable(GRANTS.get(cls.id())).filter(g -> g.level() == level)
				.map(g -> cls.name() + " gains Expertise in " + g.count() + " skill proficienc"
						+ (g.count() == 1 ? "y" : "ies") + (g.skills().isEmpty() ? "" : " among " + g.skills())
						+ ": pass expertise: [skills].");
	}

	/**
	 * The draft's Expertise decision, once the class skills are chosen and while it is not made.
	 */
	static Optional<Decision> decision(Tx tx, Row c, RulesData.Definition cls, CharacterChoices choices) {
		List<Row> skills = skills(tx, c);
		if (due(cls, 1).isEmpty() || skills.stream().noneMatch(t -> Origins.SOURCE_CLASS.equals(Origins.sourceOf(t)))
				|| skills.stream().anyMatch(Expertise::has)) {
			return Optional.empty();
		}
		int count = GRANTS.get(cls.id()).count();
		return Optional.of(Decision.of(KEY, due(cls, 1).get())
				.recordedBy("character_draft", "UPDATE", "params.changes.expertise")
				.legal(choices.skills(skills.stream().map(t -> t.str("content_ref")).toList())).choose(count, count)
				.note("Expertise doubles the Proficiency Bonus for checks with the skill (SRD 5.2.1)."));
	}

	/**
	 * The skill ids of an Expertise choice at this class level: as many as granted, each a skill
	 * the character is proficient in (or is {@code granting} at this level) without Expertise, from
	 * the grant's list when it has one.
	 */
	public static List<String> chosen(
		Tx tx, RulesData rules, Row c, RulesData.Definition cls, int level, Object value, List<?> granting) {
		Grant grant = Optional.ofNullable(GRANTS.get(cls.id())).filter(g -> g.level() == level).orElseThrow(
				() -> refused("NOT_AVAILABLE", cls.name() + " gains no Expertise at level " + level + "."));
		var ids = new ArrayList<String>();
		if (value instanceof List<?> list) {
			list.forEach(o -> rules.resolve("SKILL", String.valueOf(o)).map(RulesData.Definition::id)
					.filter(id -> !ids.contains(id)).ifPresent(ids::add));
		}
		var open = new ArrayList<>(
				skills(tx, c).stream().filter(t -> !has(t) || level == 1).map(t -> t.str("content_ref")).toList());
		granting.forEach(s -> open.add(String.valueOf(s)));
		open.removeIf(id -> !grant.skills().isEmpty() && !grant.skills().contains(id));
		if (ids.size() != grant.count() || !open.containsAll(ids)) {
			throw refused("NOT_PROFICIENT", due(cls, level).get() + " Each must be a skill you are proficient in.");
		}
		return ids;
	}

	/** Marks the skills as Expertise; at creation the choice replaces any earlier one. */
	public static void grant(Tx tx, Row c, List<String> ids, boolean replace) {
		for (Row t : skills(tx, c)) {
			var payload = new LinkedHashMap<String, Object>(
					t.isNull("payload_json") ? Map.of() : t.map("payload_json"));
			if (ids.contains(t.str("content_ref")) || replace) {
				payload.remove(KEY);
				if (ids.contains(t.str("content_ref"))) {
					payload.put(KEY, true);
				}
				tx.update("character_trait", t.id(), Map.of("payload_json", Json.write(payload)));
			}
		}
	}

	/** A violation while the class's level 1 Expertise is not chosen. */
	static Optional<Violation> missing(Tx tx, Row c, RulesData.Definition cls) {
		long held = skills(tx, c).stream().filter(Expertise::has).count();
		return due(cls, 1).filter(d -> held != GRANTS.get(cls.id()).count())
				.map(d -> new Violation(KEY, "REQUIRED", d + " " + held + " chosen."));
	}

	private static RpgException refused(String rule, String message) {
		return RpgException.validation(List.of(new Violation(KEY, rule, message)));
	}

	private static List<Row> skills(Tx tx, Row c) {
		return tx.query("SELECT * FROM character_trait WHERE character_id = ? AND kind = 'SKILL' ORDER BY id", c.id());
	}

	private static boolean has(Row trait) {
		return !trait.isNull("payload_json") && Boolean.TRUE.equals(trait.map("payload_json").get(KEY));
	}
}
