package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.IntStream;
import java.util.Map;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import se.hirt.mcp.rpg.persistence.Tx;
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
		return answered(k, m, Answer.Of.province(w, id));
	}

	/**
	 * REALM: its ruler, wars and provinces as known here, its treasury and throne in words in its
	 * own towns, the events known that name it, and its regard for the party.
	 */
	static Map<String, Object> realm(Knowledge k, Realm r) {
		int standing = Knowledge.regard(Knowledge.learned(k)).getOrDefault(r.id, 0);
		World w = k.w();
		var m = new LinkedHashMap<String, Object>();
		m.put("realm", WorldView.realmName(r));
		List<String> known = new ArrayList<>(k.facts(Knowledge.realm(r.id), true));
		if (w.provinces[k.place()].owner == r.id) {
			known.addAll(words(r));
		}
		m.put("known", known);
		m.put("events", last(k.naming(e -> e.namedRealms().contains(r.id)), WorldView.REALM_EVENTS));
		m.put("standing", WorldView.Scale.REGARD.word(standing) + " to the band");
		return answered(k, m, Answer.Of.realm(w, r));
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

	/**
	 * What the party knows where it stands; during setup, before it has a place, what is known at
	 * {@code place}, a capital or the province asked of (code design people, fault 5): before play
	 * every place holds the same, the world's state on its first day.
	 */
	static Knowledge known(Tx tx, long cid, int place) {
		int here = WorldSync.here(tx, cid);
		if (here != World.NONE) {
			return Knowledge.party(tx, cid);
		}
		// Before the clock exists, at the first minute of play.
		long minute = tx.queryOne("SELECT seq FROM game_clock WHERE campaign_id = ?", cid).map(c -> c.lng("seq"))
				.orElse(0L);
		return new Knowledge(WorldStore.world(tx, cid), WorldStore.ledger(tx, cid), WorldStore.days(tx, cid),
				WorldSync.require(place, "The realm's capital"), minute, World.NONE, null, false);
	}

	/** HISTORY of a realm by its name, else of a province. */
	static Map<String, Object> history(Tx tx, long cid, World w, String ref) {
		Realm realm = People.realm(w, ref).orElse(null);
		if (realm != null && WorldSync.provinceNamed(w, ref) == World.NONE) {
			return history(known(tx, cid, realm.capital), Answer.Of.realm(w, realm));
		}
		int p = WorldSync.province(tx, cid, w, ref);
		return history(known(tx, cid, p), Answer.Of.province(w, p));
	}

	/** HISTORY: the last lines known here that name a realm or a province, oldest first. */
	static Map<String, Object> history(Knowledge k, Answer.Of of) {
		var m = new LinkedHashMap<String, Object>();
		m.put("of", of.name());
		m.put("lines", last(k.naming(of.events()), WorldView.HISTORY_LINES));
		return answered(k, m, of);
	}

	/**
	 * A view of a far thing says where its answer points, when it holds nothing, and always when
	 * its subject is dead (code design people, section 2).
	 */
	private static Map<String, Object> answered(Knowledge k, Map<String, Object> m, Answer.Of of) {
		boolean empty = Stream.of("known", "events", "lines").map(m::get)
				.allMatch(v -> v == null || ((List<?>) v).isEmpty());
		if (empty || of.end() != World.NONE) {
			m.put("answer", Answer.of(k, of, false));
		}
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
