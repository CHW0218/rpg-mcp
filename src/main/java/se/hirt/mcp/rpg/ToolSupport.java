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

import io.quarkiverse.mcp.server.ToolResponse;
import io.quarkiverse.mcp.server.ImageContent;
import io.quarkiverse.mcp.server.TextContent;
import org.jboss.logging.Logger;
import lore.bridge.Bridge;
import se.hirt.mcp.rpg.persistence.Preview;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Renders service results as the protocol's response envelope and failures as structured tool
 * errors (MCP_PROTOCOL.md §6). Services return a result map that may carry a {@code meta} entry; it
 * is lifted out into the envelope.
 */
final class ToolSupport {

	private static final Logger LOG = Logger.getLogger(ToolSupport.class);

	private ToolSupport() {
	}

	static ToolResponse run(Engine engine, String tool, Supplier<Map<String, Object>> body) {
		try {
			return ToolResponse.success(envelope(withNow(engine, body.get())));
		} catch (Preview.Shown shown) {
			if (shown.campaignId != null) {
				Bridge.forget(engine.db(), shown.campaignId);
			}
			return shown.stale
					? error(RpgException.conflict("The preview is stale.").withDetail("preview", shown.result))
					: ToolResponse.success(envelope(shown.result));
		} catch (RpgException e) {
			LOG.debugf("%s failed: %s %s", tool, e.code(), e.getMessage());
			ToolArgs.teach(e);
			return error(e);
		} catch (RuntimeException e) {
			LOG.errorf(e, "%s failed unexpectedly", tool);
			return ToolResponse.error(Json.write(RpgException
					.internal("Internal error in " + tool + ": " + e.getClass().getSimpleName() + ": " + e.getMessage(),
							e)
					.toErrorMap()));
		} finally {
			ToolArgs.done();
		}
	}

	private static ToolResponse error(RpgException e) {
		return ToolResponse.error(Json.write(ProtocolHints.publicView(e.toErrorMap())));
	}

	static String envelope(Map<String, Object> serviceResult) {
		var result = new LinkedHashMap<>(ProtocolHints.publicView(serviceResult));
		Object meta = result.remove("meta");
		var out = new LinkedHashMap<String, Object>();
		out.put("result", result);
		if (meta != null) {
			out.put("meta", meta);
		}
		return Json.write(out);
	}

	/**
	 * A result of a campaign with a world carries the state in {@code meta.now} (Lore code design
	 * stage 6, section 1).
	 */
	private static Map<String, Object> withNow(Engine engine, Map<String, Object> result) {
		if (result.get("meta") instanceof Map<?, ?> meta && meta.get("campaign") instanceof String campaign) {
			var out = new LinkedHashMap<>(result);
			try {
				engine.db().read(tx -> Bridge.now(tx, Ref.id(campaign, Ref.CAMPAIGN))).ifPresent(now -> {
					var withNow = new LinkedHashMap<Object, Object>(meta);
					withNow.put("now", now);
					out.put("meta", withNow);
				});
			} catch (RuntimeException e) {
				// The call itself has succeeded and may be committed: it must not come back as an error.
				return result;
			}
			return out;
		}
		return result;
	}

	static ToolResponse image(Engine engine, String tool, Supplier<Map<String, Object>> body, Supplier<byte[]> png) {
		try {
			String text = envelope(withNow(engine, body.get()));
			return ToolResponse.success(java.util.List.of(new TextContent(text),
					new ImageContent(java.util.Base64.getEncoder().encodeToString(png.get()), "image/png")));
		} catch (RpgException e) {
			return error(e);
		} catch (RuntimeException e) {
			LOG.errorf(e, "%s failed unexpectedly", tool);
			return ToolResponse.error(
					Json.write(RpgException.internal("Unable to render map: " + e.getMessage(), e).toErrorMap()));
		}
	}
}
