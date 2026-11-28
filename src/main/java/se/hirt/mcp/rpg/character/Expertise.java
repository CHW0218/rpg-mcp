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
import se.hirt.mcp.rpg.choice.Option;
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

/**
 * Expertise chosen at creation: "your Proficiency Bonus is doubled for that check" (SRD 5.2.1 Rules
 * Glossary "Expertise"). It is held as {@code expertise: true} on the skill's proficiency row.
 */
public final class Expertise {

	/** Skill proficiencies a class gains Expertise in at level 1 (SRD 5.2.1 Rogue "Expertise"). */
	private static final Map<String, Integer> AT_FIRST_LEVEL = Map.of("srd5e:class/rogue", 2);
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

	/** The Expertise decision, once the class skills are chosen and while it is not yet made. */
	static Optional<Decision> decision(Tx tx, Row c, RulesData.Definition cls, CharacterChoices choices) {
		int owed = AT_FIRST_LEVEL.getOrDefault(cls.id(), 0);
		List<Row> skills = skills(tx, c);
		if (owed == 0 || skills.stream().noneMatch(t -> Origins.SOURCE_CLASS.equals(Origins.sourceOf(t)))
				|| skills.stream().anyMatch(Expertise::has)) {
			return Optional.empty();
		}
		List<Option> legal = choices.skills(skills.stream().map(t -> t.str("content_ref")).toList());
		return Optional.of(Decision.of(KEY, "Which " + owed + " skill proficiencies gain Expertise?")
				.recordedBy("character_draft", "UPDATE", "params.changes.expertise").legal(legal).choose(owed, owed)
				.note("Expertise doubles the Proficiency Bonus for checks with the skill (SRD 5.2.1)."));
	}

	/**
	 * Records the chosen skills, which must be the character's own proficiencies, as many as owed.
	 */
	static void choose(Tx tx, RulesData rules, Row c, RulesData.Definition cls, Object value) {
		int owed = AT_FIRST_LEVEL.getOrDefault(cls.id(), 0);
		if (!(value instanceof List<?> list) || list.size() != owed) {
			throw RpgException.validation(List.of(new Violation(KEY, "EXPERTISE_COUNT",
					cls.name() + " gains Expertise in exactly " + owed + " skill proficiencies at level 1.")));
		}
		var chosen = new ArrayList<String>();
		for (Object o : list) {
			rules.resolve("SKILL", String.valueOf(o)).map(RulesData.Definition::id).filter(id -> !chosen.contains(id))
					.ifPresent(chosen::add);
		}
		List<Row> skills = skills(tx, c);
		if (chosen.size() != owed || !skills.stream().map(t -> t.str("content_ref")).toList().containsAll(chosen)) {
			throw RpgException.validation(List.of(new Violation(KEY, "NOT_PROFICIENT",
					"Expertise is gained in " + owed + " different skills the character is proficient in.")));
		}
		for (Row t : skills) {
			var payload = new LinkedHashMap<String, Object>(
					t.isNull("payload_json") ? Map.of() : t.map("payload_json"));
			payload.remove(KEY);
			if (chosen.contains(t.str("content_ref"))) {
				payload.put(KEY, true);
			}
			tx.update("character_trait", t.id(),
					Map.of("payload_json", payload.isEmpty() ? "{}" : Json.write(payload)));
		}
	}

	/** A violation when the class's Expertise is owed and not chosen. */
	static Optional<Violation> missing(Tx tx, Row c, RulesData.Definition cls) {
		int owed = AT_FIRST_LEVEL.getOrDefault(cls.id(), 0);
		long held = skills(tx, c).stream().filter(Expertise::has).count();
		return held == owed ? Optional.empty() : Optional.of(new Violation(KEY, "REQUIRED",
				cls.name() + " chooses Expertise in " + owed + " skill proficiencies; " + held + " chosen."));
	}

	private static List<Row> skills(Tx tx, Row c) {
		return tx.query("SELECT * FROM character_trait WHERE character_id = ? AND kind = 'SKILL' ORDER BY id", c.id());
	}

	private static boolean has(Row trait) {
		return !trait.isNull("payload_json") && Boolean.TRUE.equals(trait.map("payload_json").get(KEY));
	}
}
