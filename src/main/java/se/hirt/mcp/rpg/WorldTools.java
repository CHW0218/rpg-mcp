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
import io.quarkiverse.mcp.server.ToolResponse;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;

import lore.bridge.Bridge;

/**
 * Lore: the strategic world behind the campaign. Holds no logic; calls {@link Bridge}.
 */
public class WorldTools {

	@Inject
	Engine engine;

	@Tool(name = "world", description = "The world that moves without the party (see get_instructions topic WORLD). Actions: "
			+ "GENERATE (mut, setup only) {seed?}; "
			+ "VIEW (read) {of?: here|leads|map|realm|province|history|place|road|audit|who|market|person, ref?: name, realm:N or location:N, days?, role?, place?, who?}; "
			+ "ACT (mut, play) {deed: take|resolve|claim|meet|slay|pay|rob|stir|siege|standing, lead?, quest?, how?, province?, person?, role?, place?, realm?, coin?, amount?, months?, delta?, reason?}.", annotations = @Tool.Annotations(destructiveHint = false, openWorldHint = false))
	ToolResponse world(@ToolArg(description = "GENERATE | VIEW | ACT")
	String action, @ToolArg(description = "campaign:N")
	String campaign, @ToolArg(description = "Idempotency key (required for mutating actions)", required = false)
	String operation_id, @ToolArg(description = "Action parameters (see description)", required = false)
	Map<String, Object> params) {
		return ToolSupport.run(engine, "world", () -> {
			String act = ToolArgs.action("world", action, List.of("GENERATE", "VIEW", "ACT"));
			String c = ToolArgs.reqCampaign("world", act, campaign);
			return switch (act) {
			case "GENERATE" -> {
				String op = ToolArgs.reqOp("world", act, operation_id);
				ToolArgs a = ToolArgs.of("world", act, "WORLD", params, "seed?", "seed");
				yield Bridge.generate(engine.db(), op, c, a.optLong("seed"));
			}
			case "VIEW" -> {
				ToolArgs a = ToolArgs.of("world", act, "WORLD", params, "of?, ref?, days?, role?, place?, who?", "of",
						"ref", "days", "role", "place", "who");
				yield Bridge.view(engine.db(), c, a.optStr("of"), a.optStr("ref"), a.optInt("days"), a.optStr("role"),
						a.optStr("place"), a.optStr("who"));
			}
			case "ACT" -> {
				String op = ToolArgs.reqOp("world", act, operation_id);
				ToolArgs a = ToolArgs.of("world", act, "WORLD", params, "deed, ...", "deed", "province", "person",
						"realm", "coin", "amount", "months", "delta", "reason", "how", "lead", "quest", "role",
						"place");
				yield Bridge.act(engine.db(), engine.rules(), op, c,
						new Bridge.Act(a.reqStr("deed"), a.optStr("province"), a.optStr("person"), a.optStr("realm"),
								a.optInt("coin"), a.optInt("amount"), a.optInt("months"), a.optInt("delta"),
								a.optStr("reason"), a.optStr("how"), a.optStr("lead"), a.optStr("quest"),
								a.optStr("role"), a.optStr("place")));
			}
			default -> throw new IllegalStateException(act);
			};
		});
	}
}
