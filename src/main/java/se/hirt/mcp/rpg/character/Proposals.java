package se.hirt.mcp.rpg.character;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import se.hirt.mcp.rpg.choice.Decision;
import se.hirt.mcp.rpg.choice.Option;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.rules.Rules;

/**
 * What a draft still owes, proposed by the engine (code design polish, section 5). The player says
 * who the character is in a sentence, and the game master records what it gives: name, species,
 * class, background, personality. Every other choice takes the rules' own recommendation, else what
 * the character carries, else the options that use the abilities their class puts first, else the
 * first; it is read back in one block and amended in one reply.
 */
final class Proposals {
	/** What only the player's sentence says: the engine does not make up who the character is. */
	private static final Set<String> SAID = Set.of("species", "class", "name", "personality");
	private static final List<String> ABILITIES = List.of("STR", "DEX", "CON", "WIS", "INT", "CHA");
	private static final String CHANGES = "params.changes.";

	private Proposals() {
	}

	/** A change to the draft, and what it chose in the options' own words. */
	record Proposal(Map<String, Object> change, Object said) {
	}

	/** The answer to {@code d} as proposed, or null when it is not the engine's to answer. */
	@SuppressWarnings("unchecked")
	static Proposal of(RulesData rules, Optional<RulesData.Definition> cls, Row c, Decision d) {
		if (SAID.contains(d.id()) || d.optional() || d.path() == null || !d.path().startsWith(CHANGES)) {
			return null;
		}
		List<String> order = order(cls);
		Object value = switch (d.id()) {
		case "ability_scores" -> scores(d, order);
		case "background_ability_scores" -> {
			List<String> three = new ArrayList<>((List<String>) d.detail("abilities"));
			three.sort(Comparator.comparingInt(order::indexOf));
			yield Map.of(three.get(0), 2, three.get(1), 1);
		}
		default -> d.options().isEmpty() ? null : pick(rules, kit(cls, c), d, order);
		};
		if (value == null) {
			return null;
		}
		Object said = value instanceof List<?> l ? l.stream().map(x -> label(d, x)).toList()
				: value instanceof Map ? value : label(d, value);
		String[] path = d.path().substring(CHANGES.length()).split("\\.");
		if ("feat_choices".equals(path[0])) {
			String owed = String.valueOf(((List<?>) d.detail("pending")).getFirst());
			value = Map.of("feat", d.detail("feat"), "spells".equals(owed) ? "spell" : owed, value);
		}
		return new Proposal(Map.of(path[0], path.length > 1 ? Map.of(path[1], value) : value), said);
	}

	private static String label(Decision d, Object value) {
		return d.options().stream().filter(o -> o.value().equals(value)).map(Option::label).findFirst()
				.orElse(String.valueOf(value));
	}

	/** The class's primary abilities, then Constitution, then its saving throws, then the rest. */
	@SuppressWarnings("unchecked")
	private static List<String> order(Optional<RulesData.Definition> cls) {
		Set<String> out = new LinkedHashSet<>();
		cls.ifPresent(x -> out.addAll((List<String>) x.payload().get("primary_abilities")));
		out.add("CON");
		cls.ifPresent(x -> out.addAll((List<String>) x.payload().get("saving_throws")));
		out.addAll(ABILITIES);
		return List.copyOf(out);
	}

	/** The array, or the scores rolled, highest to the ability put first; none before a roll. */
	@SuppressWarnings("unchecked")
	private static Map<String, Object> scores(Decision d, List<String> order) {
		Object rolled = d.detail("available_scores");
		if (rolled == null && "ROLL_4D6_DROP_LOWEST".equals(d.detail("method"))) {
			return null;
		}
		List<Integer> values = new ArrayList<>(rolled == null ? Rules.STANDARD_ARRAY
				: ((List<Number>) rolled).stream().map(Number::intValue).toList());
		values.sort(Comparator.reverseOrder());
		Map<String, Object> out = new LinkedHashMap<>();
		for (int i = 0; i < order.size(); i++) {
			out.put(order.get(i), values.get(i));
		}
		return out;
	}

	/** The items of the class's starting equipment as chosen. */
	@SuppressWarnings("unchecked")
	private static Set<String> kit(Optional<RulesData.Definition> cls, Row c) {
		Set<String> out = new LinkedHashSet<>();
		if (cls.isPresent() && c.map("creation_json").get("starting_equipment") instanceof Map<?, ?> chosen
				&& ((Map<String, Object>) cls.get().payload().get("starting_equipment"))
						.get(String.valueOf(chosen.get("option"))) instanceof Map<?, ?> option
				&& option.get("items") instanceof List<?> items) {
			items.forEach(i -> out.add(String.valueOf(((Map<?, ?>) i).get("item"))));
		}
		return out;
	}

	private static Object pick(RulesData rules, Set<String> kit, Decision d, List<String> order) {
		List<Object> picked = d.options().stream().sorted(Comparator.comparingInt(o -> rank(rules, kit, o, order)))
				.limit(d.min()).map(o -> (Object) o.value()).toList();
		return d.max() == 1 ? picked.getFirst() : picked;
	}

	/** Recommended first, then what is carried, then by the abilities an option uses. */
	private static int rank(RulesData rules, Set<String> kit, Option o, List<String> order) {
		if (o.recommended() || kit.contains(o.value())) {
			return o.recommended() ? -2 : -1;
		}
		List<String> uses = new ArrayList<>();
		if (o.details().get("ability") instanceof String a) {
			uses.add(a);
		}
		if (ABILITIES.contains(o.value())) {
			uses.add(o.value());
		}
		rules.find(o.value()).map(x -> x.payload().get("ability_scores"))
				.ifPresent(l -> ((List<?>) l).forEach(x -> uses.add(String.valueOf(x))));
		return uses.isEmpty() ? ABILITIES.size() * ABILITIES.size() : uses.stream().mapToInt(order::indexOf).sum();
	}
}
