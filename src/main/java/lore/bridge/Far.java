package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.IntStream;
import java.util.Map;
import java.util.function.Predicate;
import lore.ground.Ground;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * A place the party is not in, as known where it stands (code design stage 8, section 6): the truth
 * of it is not given at all.
 */
final class Far {
	/** A treasury under three months' income is thin. */
	static final int TREASURY_MONTHS = 3;

	private Far() {
	}

	/** PROVINCE: the truth where the party is; elsewhere its facts and events as known here. */
	static Map<String, Object> province(Knowledge k, Map<String, Long> bound, int id) {
		World w = k.w();
		if (id == k.place()) {
			return WorldView.province(w, bound, id);
		}
		var m = new LinkedHashMap<String, Object>();
		m.put("province", w.provinces[id].name);
		m.put("known", k.facts(Knowledge.province(id), true));
		m.put("events", last(k.naming(e -> e.namedProvinces().contains(id)), WorldView.REALM_EVENTS));
		m.put("region", Ref.ofNullable(Ref.LOCATION, bound.get("p" + id)));
		m.put("terrain", w.provinces[id].terrain.name().toLowerCase());
		m.put("places",
				Ground.places(w, id).stream().filter(p -> p.cause() == World.NONE || k.has(p.cause()))
						.map(p -> p.name() + " (" + p.kind().name().toLowerCase() + "): "
								+ Ref.ofNullable(Ref.LOCATION, bound.get(p.key())))
						.toList());
		return m;
	}

	/**
	 * REALM: its ruler, wars and provinces as known here, its treasury and throne in words in its
	 * own towns, the events known that name it, and its regard for the party.
	 */
	static Map<String, Object> realm(Knowledge k, Realm r, int standing) {
		World w = k.w();
		var m = new LinkedHashMap<String, Object>();
		m.put("realm", WorldView.realmName(r));
		List<String> known = new ArrayList<>(k.facts(Knowledge.realm(r.id), true));
		if (w.provinces[k.place()].owner == r.id) {
			known.addAll(words(r));
		}
		m.put("known", known);
		m.put("events", last(k.naming(e -> e.namedRealms().contains(r.id)), WorldView.REALM_EVENTS));
		m.put("standing", standing);
		return m;
	}

	/** MAP: who holds each province, who rules each realm and who is at war, as known here. */
	static Map<String, Object> map(Knowledge k) {
		var m = new LinkedHashMap<String, Object>();
		m.put("provinces", k.facts((key, value) -> key.fact() == Ledger.Fact.HOLDER, false));
		m.put("realms", k.facts((key, value) -> key.fact() == Ledger.Fact.RULER, false));
		m.put("wars", k.facts((key, value) -> key.fact() == Ledger.Fact.WAR, false));
		m.put("peoples", IntStream.range(0, WorldTuning.PEOPLES).mapToObj(i -> Nature.people(k.w(), i)).toList());
		return m;
	}

	/** HISTORY: the last lines known here that name a realm or a province, oldest first. */
	static Map<String, Object> history(Knowledge k, String of, Predicate<Event> naming) {
		var m = new LinkedHashMap<String, Object>();
		m.put("of", of);
		m.put("lines", last(k.naming(naming), WorldView.HISTORY_LINES));
		return m;
	}

	/** What anyone in a realm's own towns can say of its wealth and its ruler's hold. */
	static List<String> words(Realm r) {
		return List.of("the treasury of " + r.name + " is " + (thin(r) ? "thin" : "sound"),
				"the throne of " + r.name + " is " + WorldView.Scale.LEGITIMACY.word(r.legitimacy));
	}

	static boolean thin(Realm r) {
		return r.treasury < TREASURY_MONTHS * r.income;
	}

	/** The last {@code limit} lines known, oldest first. */
	private static List<String> last(List<Knowledge.Known> known, int limit) {
		return known.subList(Math.max(0, known.size() - limit), known.size()).stream().map(Knowledge.Known::line)
				.toList();
	}
}
