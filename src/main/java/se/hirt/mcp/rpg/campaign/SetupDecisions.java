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
package se.hirt.mcp.rpg.campaign;

import se.hirt.mcp.rpg.character.CharacterChoices;
import se.hirt.mcp.rpg.choice.*;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The setup interview as an ordered list of {@link Decision}s, derived from what the draft still
 * lacks (MCP_PROTOCOL.md §9.3.1). A campaign begins in three questions to the player: the tone and
 * limits in their words, who they are, where they begin (code design polish, section 5). Rules,
 * death and companions begin at defaults (SetupDraft.defaults) and the engine proposes the
 * character's choices; the player changes either by saying so.
 */
final class SetupDecisions {

	private static final String SETUP_TOOL = "campaign_setup";
	private static final String SETUP_UPDATE = "UPDATE";

	private SetupDecisions() {
	}

	static List<Decision> of(Tx tx, long campaignId, SetupDraft draft, CharacterChoices choices) {
		var out = new ArrayList<Decision>();
		if (draft.section("experience") == null) {
			out.add(Decision.of("tone",
					"What should the game feel like, and what should stay out of it? In the player's own words.")
					.recordedBy(SETUP_TOOL, SETUP_UPDATE, "params.changes.experience").custom()
					.detail("content_profiles",
							SetupDraft.PROFILES.stream().filter(p -> !SetupDraft.exceedsCap(p, draft.maxProfile()))
									.toList())
					.note("Record their words as experience.tone and what they rule out as excluded_themes; in the "
							+ "same call set content_profile to what their words imply (" + draft.profile()
							+ " until then). With a world the rest is what the world is: no chosen one, no plot "
							+ "made for the band."));
		}
		Long pcId = draft.playerCharacterId();
		Row pc = pcId == null ? null : tx.find("character", pcId).orElse(null);
		if (pc == null || "ARCHIVED".equals(pc.str("lifecycle"))) {
			out.add(Decision.of("player_character", "Who is the player's character? A sentence is enough.")
					.recordedBy("character_draft", "CREATE", "params.initial").custom()
					.note("Pass what the sentence gives (name, species, class, background, personality, backstory); "
							+ "the engine proposes the rest and returns it as proposed."));
		} else if ("DRAFT".equals(pc.str("lifecycle"))) {
			out.addAll(choices.decisionsFor(tx, pc, draft.abilityGeneration()));
		}
		Map<String, Object> adventure = draft.section("adventure");
		if (adventure == null || SetupDraft.openingLocationName(adventure) == null) {
			out.add(Decision.of("opening", "Where does the story begin? Offer the towns the world gives.")
					.recordedBy(SETUP_TOOL, SETUP_UPDATE, "params.changes.adventure").custom()
					.note("world:GENERATE gives the towns. Record opening_location, and a premise and immediate_goal "
							+ "of your own from what the world is there."));
		}
		if (out.isEmpty()) {
			out.add(Decision.of("campaign_review", "Start the campaign, or change something first?")
					.recordedBy(SETUP_TOOL, "COMMIT", "campaign")
					.legal(List.of(
							Option.of("COMMIT", "Start the campaign",
									"campaign_setup:COMMIT; then session:BOOTSTRAP and play from server state only."),
							Option.of("REVISE", "Change something",
									"Any section may be revisited with campaign_setup:UPDATE before commit."))));
		}
		return out;
	}
}
