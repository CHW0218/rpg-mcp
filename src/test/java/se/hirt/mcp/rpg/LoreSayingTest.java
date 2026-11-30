package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Json;

/**
 * Results cannot be misread (CODE-DESIGN-POLISH 3): no figure stands alone, a running total says it
 * is one, a duration says what it measures, a burning is named with whose it was; and no result is
 * over the client's limit.
 */
class LoreSayingTest {
	static final int CLIENT_LIMIT = 40_000, ROUND_CHARS = 2_500, STRIDE_CHARS = 4_000, FOES = 4;
	private static final Pattern BARE = Pattern.compile("-?[\\d,.]+");
	/** A run of months whose losses are summed: "for 4 months … 1,050 fell", not "fell in all". */
	private static final Pattern TOTAL = Pattern.compile("for \\d+ months.* fell\\.");
	/** A span with nothing saying what it spans. */
	private static final Pattern SPAN = Pattern.compile(
			"(?<!for |after |within |of |in office )\\b\\d[\\d,]* (?:days?|months?|years?)\\b(?! ago| old|'|'s| on the road| passed| away| of| in all| long| in office| from)");
	private static final Pattern COUNTED = Pattern.compile(
			"\\b[Tt]he (?:Second|Third|Fourth|Fifth|Sixth|Seventh|Eighth|Ninth|Tenth|\\d+(?:st|nd|rd|th)) Burning");

	@Test
	void noResultOfTheWorldsToolsIsWrittenAsCodes() throws Exception {
		List<String> faults = new ArrayList<>();
		for (long seed : new long[] {7, 1, 12}) {
			try (Engine engine = engine(tempDb("lore-saying-" + seed))) {
				String c = campaign(engine, seed, null);
				walk(faults, seed + " ", results(engine, c));
			}
		}
		assertEquals(List.of(), faults);
	}

	/** The state is sent whole when it changed, else in one line (CODE-DESIGN-POLISH 3). */
	@Test
	void theStateIsSentWholeOnlyWhenItChanged() throws Exception {
		try (Engine engine = engine(tempDb("lore-saying-now"))) {
			String c = campaign(engine, 7, "Baunthor");
			Map<String, Object> view = Map.of("of", "market");
			List<Object> sent = new ArrayList<>();
			for (ToolResponse r : List.of(tools(engine).world("VIEW", c, null, view),
					tools(engine).world("VIEW", c, null, view), LoreSecondNowTest.rest(engine, c, 24 * 60))) {
				sent.add(((Map<?, ?>) Json.readMap(((TextContent) r.firstContent()).text()).get("meta")).get("now"));
			}
			assertEquals(List.of(true, false, true), sent.stream().map(n -> n instanceof Map).toList());
			assertTrue(((String) sent.get(1)).startsWith("Tuesday 1 December, year 200; Baunthor, "), sent::toString);
		}
	}

	/**
	 * A preview needs no operation id, so no tool's schema may demand one (play-test 5, sonnet D).
	 */
	@Test
	void noToolDemandsAnOperationIdOfAPreview() {
		for (Class<?> tools : List.of(RpgTools.class, WorldTools.class, EconomyTools.class, LivingWorldTools.class,
				MapTools.class)) {
			for (var m : tools.getDeclaredMethods()) {
				for (var p : m.getParameters()) {
					var arg = p.getAnnotation(io.quarkiverse.mcp.server.ToolArg.class);
					assertFalse(p.getName().equals("operation_id") && arg != null && arg.required(), m::getName);
				}
			}
		}
	}

	/** Every view, the deeds a scene uses, a month's stride, a journey and a round of a fight. */
	static Map<String, ToolResponse> results(Engine engine, String c) {
		WorldTools world = tools(engine);
		RpgTools rpg = new RpgTools();
		rpg.engine = engine;
		LivingWorldTools travel = new LivingWorldTools();
		travel.engine = engine;
		var out = new java.util.LinkedHashMap<String, ToolResponse>();
		Map<String, Object> here = ok(world.world("VIEW", c, null, Map.of("of", "here")));
		String town = (String) here.get("province"), realm = (String) here.get("owner");
		List<?> places = (List<?>) here.get("places");
		String site = places.stream().map(String::valueOf).filter(p -> !p.contains("(town)")).findFirst()
				.orElse(String.valueOf(places.getFirst()));
		String road = String.valueOf(((List<?>) here.get("neighbours")).getFirst());
		for (Map<String, Object> view : List.<Map<String, Object>> of(Map.of("of", "here"), Map.of("of", "leads"),
				Map.of("of", "map"), Map.of("of", "realm", "ref", realm), Map.of("of", "province", "ref", town),
				Map.of("of", "history", "ref", town),
				Map.of("of", "place", "ref", site.substring(site.indexOf("location:"))),
				Map.of("of", "road", "ref", road.substring(0, road.indexOf(" ("))),
				Map.of("of", "who", "role", "innkeeper"), Map.of("of", "market"),
				Map.of("of", "person", "who", "innkeeper"))) {
			out.put("view " + view, world.world("VIEW", c, null, view));
		}
		out.put("meet", world.world("ACT", c, op(), Map.of("deed", "meet", "role", "innkeeper")));
		out.put("tell", world.world("ACT", c, op(), Map.of("deed", "tell", "to", "innkeeper", "what", town)));
		out.put("give", world.world("ACT", c, op(), Map.of("deed", "give", "to", "innkeeper", "coin", "1 sp")));
		out.put("promise", world.world("ACT", c, op(),
				Map.of("deed", "promise", "to", "innkeeper", "terms", "service", "judged", "hesitant")));
		out.put("stride", rpg.restTime("ADVANCE", c, op(), Map.of("minutes", 30 * 24 * 60)));
		String next = road.substring(0, road.indexOf(" ("));
		out.put("journey", travel.worldTravel("MOVE_PARTY", c, op(), Map.of("to", next)));
		String pc = LoreBindTest.pcRef(engine, c);
		List<String> boars = new ArrayList<>();
		for (int i = 0; i < FOES; i++) {
			boars.add((String) ok(rpg.character("MATERIALIZE", c, op(), Map.of("source", "srd5e:creature/boar")))
					.get("character"));
		}
		List<String> all = new ArrayList<>(boars);
		all.add(pc);
		ok(rpg.encounter("START", c, op(), Map.of("sides", Map.of("party", List.of(pc), "foes", boars), "zones",
				meleeZones(all.toArray(String[]::new)))));
		// The player's blow, then the foes' round in one call: one or two calls a round (POLISH 3).
		if (pc.equals(((Map<?, ?>) ok(rpg.encounter("STATE", c, null, Map.of())).get("turn")).get("character"))) {
			out.put("blow", rpg.encounter("ACTION", c, op(), Map.of("actor", pc, "action",
					Map.of("kind", "ATTACK", "target", boars.getFirst()), "end_turn", true)));
		}
		out.put("round", rpg.encounter("ACTION", c, op(), Map.of("turns", boars.stream()
				.map(b -> Map.of("actor", b, "action", Map.of("kind", "ATTACK", "target", pc))).toList())));
		return out;
	}

	static void walk(List<String> faults, String where, Map<String, ToolResponse> results) {
		results.forEach((label, r) -> {
			String text = ((TextContent) r.firstContent()).text();
			int blow = results.containsKey("blow") ? ((TextContent) results.get("blow").firstContent()).text().length()
					: 0;
			int most = label.equals("round") ? ROUND_CHARS - blow
					: label.equals("stride") ? STRIDE_CHARS : CLIENT_LIMIT;
			if (text.length() > most) {
				faults.add(where + label + ": " + text.length() + " characters, over " + most);
			}
			if (r.isError()) {
				faults.add(where + label + " failed: " + text);
			} else {
				Map<String, Object> m = Json.readMap(text);
				walk(faults, where + label + " ", "result", m.get("result"));
				// Before its holder is met, a den away from the band is not told (POLISH 3; zh audit B2).
				if (label.equals("view {of=leads}")) {
					((List<?>) ((Map<?, ?>) m.get("result")).get("leads")).stream().map(l -> ((Map<?, ?>) l).get("den"))
							.filter(d -> d instanceof String said && !said.startsWith("where and how many"))
							.forEach(d -> faults.add(where + label + " den told unasked: " + d));
				}
				if (m.get("meta") instanceof Map<?, ?> meta) {
					walk(faults, where + label + " ", "now", meta.get("now"));
				}
			}
		});
	}

	private static void walk(List<String> faults, String where, String key, Object v) {
		switch (v) {
		case Map<?, ?> m -> m.forEach((k, x) -> walk(faults, where + "." + k, String.valueOf(k), x));
		case List<?> l -> l.forEach(x -> walk(faults, where, key, x));
		case Number n when !key.endsWith("_ft") -> faults.add(where + ": " + n);
		case String s -> {
			for (Pattern p : List.of(BARE, TOTAL, SPAN, COUNTED)) {
				var found = p.matcher(s);
				if (p == BARE ? found.matches() : found.find()) {
					faults.add(where + ": " + (p == BARE ? s : found.group()) + " in \"" + s + "\"");
				}
			}
		}
		default -> {
		}
		}
	}
}
