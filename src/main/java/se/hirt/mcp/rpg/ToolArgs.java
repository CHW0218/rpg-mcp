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

import se.hirt.mcp.rpg.persistence.Preview;
import se.hirt.mcp.rpg.protocol.ErrorCode;
import se.hirt.mcp.rpg.protocol.RpgException;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Validated, self-documenting argument parser for consolidated domain tools. Every error names the
 * tool, action, accepted parameter keys and (when relevant) the {@code get_instructions(topic)}
 * manual so AI clients recover in one turn without guessing.
 */
final class ToolArgs {

	private final String tool;
	private final String action;
	private final String helpTopic;
	private final Map<String, Object> params;
	private final String expectedParams;

	private ToolArgs(String tool, String action, String helpTopic, Map<String, Object> params, String expectedParams) {
		this.tool = tool;
		this.action = action;
		this.helpTopic = helpTopic;
		this.params = params == null ? Map.of() : params;
		this.expectedParams = expectedParams;
	}

	/** A preview consumes no operation id (Database.mutate), so it needs none. */
	private static final String PREVIEW_OPERATION = "preview";

	/** A name this many letters from a known one is offered in its place. */
	private static final int MAX_EDITS = 3;

	/**
	 * What has been parsed of the current call, for a refusal that teaches (Lore "ask first" §3).
	 */
	private static final class Call {
		String tool, action, campaign, operationId, expected;
		Map<String, Object> params;
		List<String> legal, didYouMean = List.of();
		/** A parameter refused for its shape, and that parameter in the right shape. */
		String wrongKey;
		Object rightShape;
	}

	/**
	 * The right shape of a parameter whose parser declares only "an object" or "a list": one
	 * example each, shown in a refusal of the wrong shape.
	 */
	private static final Map<String, Object> SHAPES = Map.of("sides",
			Map.of("party", List.of("character:1"), "foes", List.of("character:2")), "hit_dice",
			Map.of("character:1", 1), "query", Map.of("kind", "SCENE"), "options", Map.of("surprised", List.of("foes")),
			"change", Map.of("kind", "HEAL", "amount", 5), "action", Map.of("kind", "ATTACK", "target", "character:2"),
			"choice", Map.of("option", "DECLINE"), "importance", "NOTABLE", "environment", "dim forest, wet ground");

	private static final ThreadLocal<Call> CALL = ThreadLocal.withInitial(Call::new);

	/** Normalizes and validates {@code action} against the legal actions for {@code tool}. */
	static String action(
		String tool, String raw, String campaign, Map<String, Object> params, List<String> legalActions) {
		Call call = CALL.get();
		call.tool = tool;
		call.campaign = campaign;
		call.params = params == null ? Map.of() : params;
		call.legal = legalActions;
		if (raw == null || raw.isBlank()) {
			throw RpgException.invalidArgument("Missing 'action' for " + tool + ". Legal actions: " + legalActions)
					.withDetail("tool", tool).withDetail("legal_actions", legalActions);
		}
		String normalized = raw.trim().toUpperCase(Locale.ROOT);
		if (!legalActions.contains(normalized)) {
			call.didYouMean = nearest(normalized, legalActions);
			call.action = call.didYouMean.isEmpty() ? null : call.didYouMean.get(0);
			throw RpgException
					.invalidArgument("Unknown action '" + raw + "' for " + tool + ". Legal actions: " + legalActions)
					.withDetail("tool", tool).withDetail("legal_actions", legalActions);
		}
		call.action = normalized;
		ask(call.params);
		return normalized;
	}

	/** Validates parameter keys for an action and returns a typed accessor. */
	static ToolArgs of(
		String tool, String action, String helpTopic, Map<String, Object> params, String expectedParams,
		String ... allowedKeys) {
		var safe = new LinkedHashMap<String, Object>(params == null ? Map.of() : params);
		ask(safe);
		safe.remove("preview");
		safe.remove("token");
		Call call = CALL.get();
		call.tool = tool;
		call.action = action;
		call.params = safe;
		call.expected = expectedParams;
		Set<String> allowed = Set.of(allowedKeys);
		var unknown = new ArrayList<String>();
		var near = new ArrayList<String>();
		for (String key : safe.keySet()) {
			if (!allowed.contains(key)) {
				unknown.add(key);
				near.addAll(nearest(key, allowed));
			}
		}
		if (!unknown.isEmpty()) {
			call.didYouMean = near;
			var err = RpgException
					.invalidArgument("Unknown parameter(s) " + unknown + " for " + tool + ":" + action
							+ ". Expected params: " + expectedParams)
					.withDetail("tool", tool).withDetail("action", action)
					.withDetail("expected_params", expectedParams);
			if (helpTopic != null) {
				err.withDetail("help_topic", helpTopic);
			}
			throw err;
		}
		return new ToolArgs(tool, action, helpTopic, safe, expectedParams);
	}

	/**
	 * A preview is asked at the call's first parse, before anything can mutate, and only by a
	 * boolean: a "true" string would otherwise commit the act unmarked.
	 */
	private static void ask(Map<String, Object> params) {
		Object preview = params.get("preview"), token = params.get("token");
		if (preview != null && !(preview instanceof Boolean)) {
			CALL.get().wrongKey = "preview";
			CALL.get().rightShape = true;
			throw RpgException.invalidArgument("preview must be the boolean true or false; nothing was done.");
		}
		if (preview != null || token != null) {
			Preview.ask(new Preview.Ask(Boolean.TRUE.equals(preview),
					token instanceof Number n ? Long.valueOf(n.longValue()) : null));
		}
	}

	/** Requires a non-blank {@code campaign} argument. */
	static String reqCampaign(String tool, String action, String campaign) {
		CALL.get().campaign = campaign;
		if (campaign == null || campaign.isBlank()) {
			throw RpgException.invalidArgument("Missing required 'campaign' for " + tool + ":" + action)
					.withDetail("tool", tool).withDetail("action", action);
		}
		return campaign;
	}

	/** Requires a non-blank {@code operation_id} argument for mutating actions. */
	static String reqOp(String tool, String action, String operationId) {
		Call call = CALL.get();
		boolean preview = call.params != null && Boolean.TRUE.equals(call.params.get("preview"));
		if ((operationId == null || operationId.isBlank()) && preview) {
			return PREVIEW_OPERATION;
		}
		call.operationId = operationId == null || operationId.isBlank() ? "<new operation id>" : operationId;
		if (operationId == null || operationId.isBlank()) {
			throw RpgException
					.invalidArgument("Missing required 'operation_id' for mutating action " + tool + ":" + action)
					.withDetail("tool", tool).withDetail("action", action);
		}
		return operationId;
	}

	/** Ends the call: what it asked and what was parsed of it are dropped. */
	static void done() {
		CALL.remove();
		Preview.ask(null);
	}

	/**
	 * A refusal of the call's arguments carries what the action takes, the call as it should have
	 * been sent (the parameters it takes, a placeholder for each missing one), and the nearest
	 * names when a name was wrong.
	 */
	static void teach(RpgException e) {
		Call call = CALL.get();
		if (call.tool == null || e.code() != ErrorCode.INVALID_ARGUMENT && e.code() != ErrorCode.VALIDATION_FAILED) {
			return;
		}
		e.withDetail("expected", call.expected != null ? call.expected : call.legal);
		if (!call.didYouMean.isEmpty()) {
			e.withDetail("did_you_mean", call.didYouMean);
		}
		// Before the action's parameters are known, the call's own are kept.
		var params = new LinkedHashMap<String, Object>(call.expected == null ? call.params : Map.of());
		for (String name : call.expected == null ? new String[0] : call.expected.split(",\\s*")) {
			String key = name.replace("?", "");
			if (call.params.get(key) != null || !name.endsWith("?") && !name.startsWith("(")) {
				params.put(key, unrejected(key, call.params.getOrDefault(key, "<" + key + ">"), e));
			}
		}
		if (params.containsKey(call.wrongKey)) {
			params.put(call.wrongKey, call.rightShape);
		}
		var example = new LinkedHashMap<String, Object>();
		example.put("tool", call.tool);
		example.put("action", call.action);
		example.put("campaign", call.campaign);
		example.put("operation_id", call.operationId);
		example.put("params", params);
		example.values().removeIf(Objects::isNull);
		e.withDetail("example", example);
	}

	/**
	 * A value the refusal quotes as rejected is never the example: the known name it is near, or a
	 * placeholder.
	 */
	@SuppressWarnings("unchecked")
	private static Object unrejected(String key, Object value, RpgException e) {
		if (value instanceof Map<?, ?> m) {
			var out = new LinkedHashMap<String, Object>();
			((Map<String, Object>) m).forEach((k, v) -> out.put(k, unrejected(k, v, e)));
			return out;
		}
		if (!(value instanceof String s) || !e.getMessage().contains("'" + s + "'")) {
			return value;
		}
		return e.details().get("did_you_mean") instanceof List<?> near && !near.isEmpty() ? near.getFirst()
				: "<" + key + ">";
	}

	/** The candidates that contain the name or it them, or that differ from it in a few letters. */
	private static List<String> nearest(String name, Collection<String> candidates) {
		return candidates.stream().filter(c -> distance(name, c) <= MAX_EDITS)
				.sorted(Comparator.comparingInt((String c) -> distance(name, c)).thenComparing(c -> c)).toList();
	}

	/**
	 * Letters one name has and the other lacks, counted both ways: a typo or a swap costs little.
	 */
	private static int distance(String name, String candidate) {
		String a = name.toUpperCase(Locale.ROOT), b = candidate.toUpperCase(Locale.ROOT);
		int[] count = new int[Character.MAX_VALUE + 1];
		a.chars().forEach(c -> count[c]++);
		b.chars().forEach(c -> count[c]--);
		return a.contains(b) || b.contains(a) ? 0 : java.util.Arrays.stream(count).map(Math::abs).sum();
	}

	/** A parameter of the wrong shape: the refusal's example shows it in the right one. */
	private RpgException wrong(String key, String shape, Object example) {
		Call call = CALL.get();
		call.wrongKey = key;
		call.rightShape = SHAPES.getOrDefault(key, example);
		return bad("Parameter '" + key + "' must be " + shape);
	}

	private RpgException bad(String message) {
		var err = RpgException
				.invalidArgument(message + " (" + tool + ":" + action + "; expected params: " + expectedParams + ")")
				.withDetail("tool", tool).withDetail("action", action).withDetail("expected_params", expectedParams);
		if (helpTopic != null) {
			err.withDetail("help_topic", helpTopic);
		}
		return err;
	}

	String reqStr(String key) {
		Object v = params.get(key);
		if (v == null) {
			throw bad("Missing required parameter '" + key + "'");
		}
		if (!(v instanceof String s)) {
			throw wrong(key, "a string", "<" + key + ">");
		}
		return s;
	}

	String optStr(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (!(v instanceof String s)) {
			throw wrong(key, "a string", "<" + key + ">");
		}
		return s;
	}

	String optStr(String key, String fallback) {
		String s = optStr(key);
		return s == null ? fallback : s;
	}

	int reqInt(String key) {
		Integer v = optInt(key);
		if (v == null) {
			throw bad("Missing required integer parameter '" + key + "'");
		}
		return v;
	}

	Integer optInt(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (v instanceof Number n) {
			double d = n.doubleValue();
			if (Double.isFinite(d) && d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) {
				return n.intValue();
			}
		}
		throw wrong(key, "an integer", 1);
	}

	int optInt(String key, int fallback) {
		Integer v = optInt(key);
		return v == null ? fallback : v;
	}

	long reqLong(String key) {
		Long v = optLong(key);
		if (v == null) {
			throw bad("Missing required integer parameter '" + key + "'");
		}
		return v;
	}

	Long optLong(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (v instanceof Number n) {
			if (n instanceof Byte || n instanceof Short || n instanceof Integer || n instanceof Long) {
				return n.longValue();
			}
			if (n instanceof BigInteger bi) {
				try {
					return bi.longValueExact();
				} catch (ArithmeticException ignored) {
					throw wrong(key, "an integer", 1);
				}
			}
			if (n instanceof BigDecimal bd) {
				try {
					return bd.longValueExact();
				} catch (ArithmeticException ignored) {
					throw wrong(key, "an integer", 1);
				}
			}
			double d = n.doubleValue();
			if (Double.isFinite(d) && d == Math.rint(d) && d >= -0x1p63 && d < 0x1p63) {
				return (long) d;
			}
		}
		throw wrong(key, "an integer", 1);
	}

	double reqDouble(String key) {
		Double v = optDouble(key);
		if (v == null) {
			throw bad("Missing required numeric parameter '" + key + "'");
		}
		return v;
	}

	Double optDouble(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (v instanceof Number n && Double.isFinite(n.doubleValue())) {
			return n.doubleValue();
		}
		throw wrong(key, "a number", 1);
	}

	double optDouble(String key, double fallback) {
		Double v = optDouble(key);
		return v == null ? fallback : v;
	}

	boolean reqBool(String key) {
		Boolean v = optBool(key);
		if (v == null) {
			throw bad("Missing required boolean parameter '" + key + "'");
		}
		return v;
	}

	Boolean optBool(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (v instanceof Boolean b) {
			return b;
		}
		// The example keeps what was meant: "false" as a word is false.
		throw wrong(key, "a boolean", !"false".equalsIgnoreCase(String.valueOf(v).trim()));
	}

	boolean optBool(String key, boolean fallback) {
		Boolean v = optBool(key);
		return v == null ? fallback : v;
	}

	Object reqObj(String key) {
		Object v = params.get(key);
		if (v == null) {
			throw bad("Missing required parameter '" + key + "'");
		}
		return v;
	}

	Object optObj(String key) {
		return params.get(key);
	}

	Map<String, Object> reqMap(String key) {
		Map<String, Object> v = optMap(key);
		if (v == null) {
			throw bad("Missing required object parameter '" + key + "'");
		}
		return v;
	}

	Map<String, Object> optMap(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (v instanceof Map<?, ?> m) {
			var copy = new LinkedHashMap<String, Object>();
			for (var e : m.entrySet()) {
				copy.put(String.valueOf(e.getKey()), e.getValue());
			}
			return copy;
		}
		throw wrong(key, "a JSON object", Map.of());
	}

	Map<String, Object> optMapOrEmpty(String key) {
		Map<String, Object> v = optMap(key);
		return v == null ? Map.of() : v;
	}

	List<Object> optList(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (v instanceof List<?> list) {
			return new ArrayList<>(list);
		}
		throw wrong(key, "a list", List.of());
	}

	List<String> optStringList(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (v instanceof List<?> list) {
			var out = new ArrayList<String>(list.size());
			for (Object item : list) {
				if (!(item instanceof String s)) {
					throw wrong(key, "a list of strings", List.of("<" + key + ">"));
				}
				out.add(s);
			}
			return out;
		}
		throw wrong(key, "a list of strings", List.of("<" + key + ">"));
	}

	List<Map<String, Object>> reqMapList(String key) {
		List<Map<String, Object>> list = optMapList(key);
		if (list == null) {
			throw bad("Missing required list parameter '" + key + "'");
		}
		return list;
	}

	List<Map<String, Object>> optMapList(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (v instanceof List<?> list) {
			var out = new ArrayList<Map<String, Object>>(list.size());
			for (Object item : list) {
				if (!(item instanceof Map<?, ?> m)) {
					throw wrong(key, "a list of objects", List.of(Map.of()));
				}
				var copy = new LinkedHashMap<String, Object>();
				for (var e : m.entrySet()) {
					copy.put(String.valueOf(e.getKey()), e.getValue());
				}
				out.add(copy);
			}
			return out;
		}
		throw wrong(key, "a list of objects", List.of(Map.of()));
	}

	Map<String, String> reqStringMap(String key) {
		Map<String, String> m = optStringMap(key);
		if (m == null) {
			throw bad("Missing required string-map parameter '" + key + "'");
		}
		return m;
	}

	Map<String, String> optStringMap(String key) {
		Object v = params.get(key);
		if (v == null) {
			return null;
		}
		if (v instanceof Map<?, ?> m) {
			var out = new LinkedHashMap<String, String>();
			for (var e : m.entrySet()) {
				if (!(e.getValue() instanceof String s)) {
					throw wrong(key, "a JSON object mapping strings to strings", Map.of("<name>", "<value>"));
				}
				out.put(String.valueOf(e.getKey()), s);
			}
			return out;
		}
		throw wrong(key, "a JSON object mapping strings to strings", Map.of("<name>", "<value>"));
	}

	Map<String, List<String>> reqStringListMap(String key) {
		Object v = params.get(key);
		if (v == null) {
			throw bad("Missing required object parameter '" + key + "'");
		}
		if (v instanceof Map<?, ?> m) {
			var out = new LinkedHashMap<String, List<String>>();
			for (var e : m.entrySet()) {
				if (!(e.getValue() instanceof List<?> list)) {
					throw wrong(key, "an object of side names to lists of characters", SHAPES.get("sides"));
				}
				var refs = new ArrayList<String>(list.size());
				for (Object item : list) {
					if (!(item instanceof String s)) {
						throw wrong(key, "an object of side names to lists of characters", SHAPES.get("sides"));
					}
					refs.add(s);
				}
				out.put(String.valueOf(e.getKey()), refs);
			}
			return out;
		}
		throw wrong(key, "a JSON object", Map.of());
	}
}
