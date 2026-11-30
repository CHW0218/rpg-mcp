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
package se.hirt.mcp.rpg;

import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.choice.*;
import se.hirt.mcp.rpg.content.RulesData;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.TestCampaigns.map;
import static se.hirt.mcp.rpg.TestCampaigns.op;

/**
 * Structured decisions (MCP_PROTOCOL.md §9.3.1): every setting the player decides on is returned by
 * the server as an ordered list of decisions, each carrying every legal option with a description,
 * derived from one source — never authored twice in tool descriptions.
 */
class DecisionsTest {

	@SuppressWarnings("unchecked")
	private static Map<String, Object> m(Object o) {
		return (Map<String, Object>) o;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> decisions(Map<String, Object> response) {
		return (List<Map<String, Object>>) response.get("decisions");
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> options(Map<String, Object> decision) {
		return (List<Map<String, Object>>) decision.get("options");
	}

	private static List<String> ids(Map<String, Object> response) {
		return decisions(response).stream().map(d -> (String) d.get("id")).toList();
	}

	private static void assertDescribed(List<Map<String, Object>> options) {
		assertFalse(options.isEmpty());
		for (Map<String, Object> o : options) {
			assertNotNull(o.get("value"), o.toString());
			assertFalse(String.valueOf(o.get("label")).isBlank(), o.toString());
			assertFalse(String.valueOf(o.get("description")).isBlank(), "option without description: " + o);
		}
	}

	@Test
	void everyLegalValueIsDescribedExactlyOnce() {
		List<Class<? extends Enum<?>>> enums = List.of(ContentProfile.class, AbilityGeneration.class, Progression.class,
				GmOverridePolicy.class, ContinuationPolicy.class, Authorship.class, Alignment.class,
				se.hirt.mcp.rpg.choice.HpProgression.class, se.hirt.mcp.rpg.choice.XpPolicy.class,
				se.hirt.mcp.rpg.choice.CompanionLevelUp.class);
		for (Class<? extends Enum<?>> type : enums) {
			int recommended = 0;
			for (Enum<?> constant : type.getEnumConstants()) {
				Described d = (Described) constant;
				assertFalse(d.label().isBlank(), type.getSimpleName() + "." + constant + " has no label");
				assertTrue(d.description().length() > 20,
						type.getSimpleName() + "." + constant + " has no real description");
				if (d.recommended()) {
					recommended++;
				}
			}
			assertTrue(recommended <= 1, type.getSimpleName() + " recommends more than one value");
		}
		assertEquals(ContentProfile.PEGI_3, ContentProfile.capForAge(6));
		assertEquals(ContentProfile.PEGI_12, ContentProfile.capForAge(14));
		assertEquals(ContentProfile.PEGI_18, ContentProfile.capForAge(53));
	}

	@Test
	void seedContentCarriesSummaries() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("summaries"))) {
			for (String kind : List.of("SPECIES", "CLASS", "SKILL")) {
				List<RulesData.Definition> defs = engine.rules().ofKind(kind);
				assertFalse(defs.isEmpty(), kind);
				for (RulesData.Definition d : defs) {
					assertTrue(d.payload().get("summary") instanceof String s && s.length() > 20,
							d.id() + " has no summary");
					assertTrue(d.summary().containsKey("summary"), d.id());
				}
			}
			Map<String, Object> spells = engine.content().definitions(null, "SPELL", null, "sorcerer", null, null, null,
					100, "SUMMARY");
			@SuppressWarnings("unchecked")
			List<Map<String, Object>> items = (List<Map<String, Object>>) spells.get("items");
			assertFalse(items.isEmpty());
			for (Map<String, Object> item : items) {
				assertTrue(item.get("level") instanceof Integer, item.toString());
				assertNotNull(item.get("school"), item.toString());
				assertTrue(((List<?>) item.get("classes")).contains("sorcerer"), item.toString());
				assertFalse(String.valueOf(item.get("summary")).isBlank(), item.toString());
			}
		}
	}

	/**
	 * No tone is assumed (code design polish, section 5): delegated, the guidance is what the world
	 * is.
	 */
	@Test
	void aDelegatedExperienceAssumesNoTone() throws Exception {
		try (Engine engine = TestCampaigns.engine(TestCampaigns.tempDb("no-tone"))) {
			String campaign = (String) engine.campaigns().create(op(), null, null).get("campaign");
			engine.campaigns().updateSetup(op(), campaign, null, map("experience", "SURPRISE_ME"));
			String pc = (String) engine.characters()
					.createDraft(op(), campaign,
							map("name", "Tav", "species", "Dwarf", "class", "Fighter", "personality", "Wry."), true)
					.get("character");
			engine.characters().commitDraft(op(), campaign, pc, null);
			engine.campaigns().updateSetup(op(), campaign, null,
					map("adventure", map("premise", "x", "opening_location", "Beach", "immediate_goal", "y")));
			engine.campaigns().commitSetup(op(), campaign, null);
			Map<String, Object> ctx = m(engine.sessions().bootstrap(op(), campaign, null).get("campaign"));
			assertNull(m(ctx.get("experience_preferences")).get("fantasy_style"));
			assertTrue(String.valueOf(ctx.get("experience_guidance")).contains("no chosen one"));
			assertEquals("PEGI_16", ctx.get("content_profile"));
			assertFalse(ctx.toString().contains("Baldur"), ctx::toString);
		}
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> castList(List<?> l) {
		return (List<Map<String, Object>>) l;
	}

	/** Tool descriptions point at the decisions; they never re-enumerate legal values. */
	@Test
	void toolDescriptionsDoNotDoubleBookLegalValues() {
		var texts = new ArrayList<String>();
		for (Class<?> group : List.of(RpgTools.class, MapTools.class, EconomyTools.class, LivingWorldTools.class)) {
			for (Method method : group.getDeclaredMethods()) {
				Tool tool = method.getAnnotation(Tool.class);
				if (tool == null) {
					continue;
				}
				texts.add(tool.name() + ": " + tool.description());
				for (Parameter p : method.getParameters()) {
					ToolArg arg = p.getAnnotation(ToolArg.class);
					if (arg != null) {
						texts.add(tool.name() + "." + p.getName() + ": " + arg.description());
					}
				}
			}
		}
		assertTrue(texts.size() > 50,
				"expected the @Tool annotations to be readable at runtime, found " + texts.size());
		for (String text : texts) {
			for (Class<? extends Enum<?>> type : List.<Class<? extends Enum<?>>> of(ContentProfile.class,
					AbilityGeneration.class, ContinuationPolicy.class, GmOverridePolicy.class, Alignment.class)) {
				long mentioned = java.util.Arrays.stream(type.getEnumConstants()).filter(c -> text.contains(c.name()))
						.count();
				assertTrue(mentioned < type.getEnumConstants().length,
						"tool text enumerates " + type.getSimpleName() + " instead of pointing at decisions: " + text);
			}
		}
	}
}
