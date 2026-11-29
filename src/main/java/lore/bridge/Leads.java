package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * Work near the party (code design wants, section 1): the wants of the towns within reach that a
 * band can end and whose news has reached the party (stage 8, section 6), and the sites to delve;
 * nearest first, at most 20.
 */
final class Leads {
	static final int DEFAULT_DAYS = 12, MAX_LEADS = 20, MAX_DELVES = 4, MAX_OF_A_KIND = 5;
	private static final Set<PlaceKind> DELVE = EnumSet.of(PlaceKind.RUIN, PlaceKind.VAULT, PlaceKind.FALLEN_COURT,
			PlaceKind.BATTLEFIELD);

	private record Lead(int days, Wants.End end, Map<String, Object> view) {
	}

	/**
	 * A want's id, stable while it stands: its kind, the holder's province, and what ends it with
	 * what it is about, e.g. {@code safety:p12:settle-bandits}; a site's {@code delve:p12:e345}.
	 */
	record Id(Wants.Kind kind, int province, String about) {
		static Id parse(String id) {
			String[] parts = id == null ? new String[0] : id.split(":");
			try {
				Id out = new Id(Wants.Kind.valueOf(parts[0].toUpperCase()), Integer.parseInt(parts[1].substring(1)),
						parts[2]);
				out.end();
				return out;
			} catch (RuntimeException e) {
				throw Refs.refused("lead", "an id from world:VIEW leads or a person's wants", id, List.of());
			}
		}

		Wants.End end() {
			return kind == Wants.Kind.DELVE ? Wants.End.DELVE : Wants.End.valueOf(about.split("-")[0].toUpperCase());
		}

		/** What follows the end: a trouble's kind, `p{n}`, `e{n}` or a find. */
		String tag() {
			return kind == Wants.Kind.DELVE ? about : about.substring(about.indexOf('-') + 1);
		}

		/** Who holds taken work: the captain a wall, the merchant an escort, else the reeve. */
		Wants.Holder holder() {
			return new Wants.Holder(
					end() == Wants.End.WALL ? Locals.Role.CAPTAIN
							: end() == Wants.End.ESCORT ? Locals.Role.MERCHANT : Locals.Role.REEVE,
					World.NONE, province);
		}

		/** The province the tag names, else the holder's. */
		int place() {
			return tag().matches("p\\d+") ? Integer.parseInt(tag().substring(1)) : province;
		}

		@Override
		public String toString() {
			return kind.name().toLowerCase() + ":p" + province + ":" + about;
		}
	}

	private Leads() {
	}

	/** The lead the party can see with that id, at any distance. */
	static Map<String, Object> find(Knowledge k, Map<String, Long> bound, String id, int swords) {
		List<Map<String, Object>> leads = of(k, bound, Integer.MAX_VALUE, swords);
		return leads.stream().filter(l -> l.get("id").equals(id)).findFirst().orElseThrow(() -> Refs.refused("lead",
				"an id from world:VIEW leads", id, leads.stream().map(l -> (String) l.get("id")).toList()));
	}

	/** The leads of the towns within {@code range} road days of the party, wages for its swords. */
	static List<Map<String, Object>> of(Knowledge k, Map<String, Long> bound, int range, int swords) {
		World w = k.w();
		int here = k.place();
		int[][] roads = Seasons.roads(w, k.days());
		Map<Ledger.Key, List<Ledger.Entry>> facts = k.facts();
		Map<Integer, Integer> standing = Knowledge.regard(Knowledge.learned(k));
		List<Integer> emptied = k.ledger().done.stream().filter(d -> d.deed().kind() == Deeds.Kind.EMPTY_SITE)
				.map(d -> d.deed().target()).toList();
		List<Lead> out = new ArrayList<>();
		for (Province p : w.provinces) {
			if (roads[here][p.id] > range) {
				continue;
			}
			Wants.of(k, p.id).stream().filter(x -> x.end().lead() && reached(k, facts, x))
					.forEach(x -> out.add(new Lead(roads[here][p.id], x.end(), lead(k, bound, standing, x, swords))));
			for (Place place : Ground.places(w, p.id)) {
				if (DELVE.contains(place.kind()) && !emptied.contains(place.cause())
						&& (p.id == here || k.has(place.cause()))) {
					var m = new LinkedHashMap<String, Object>();
					m.put("id", new Id(Wants.Kind.DELVE, p.id, "e" + place.cause()).toString());
					m.put("kind", "delve");
					m.put("cause", Places.made(w, place));
					m.put("ends_by", "delve");
					m.put("where", p.name);
					m.put("place", Ref.ofNullable(Ref.LOCATION, bound.get(place.key())));
					m.put("days", roads[here][p.id]);
					m.put("said_of_it", Places.said(w, place));
					out.add(new Lead(roads[here][p.id], Wants.End.DELVE, m));
				}
			}
		}
		Map<Wants.End, Integer> taken = new EnumMap<>(Wants.End.class);
		return out.stream().sorted(Comparator.comparingInt(Lead::days).thenComparing(Lead::end)).filter(
				l -> taken.merge(l.end(), 1, Integer::sum) <= (l.end() == Wants.End.DELVE ? MAX_DELVES : MAX_OF_A_KIND))
				.limit(MAX_LEADS).map(Lead::view).toList();
	}

	/**
	 * The want, where it is done, how far its holder is, its payer's standing, a trouble's den: as
	 * its holder tells it, exact once the band is there (code design people, section 3).
	 */
	private static Map<String, Object> lead(
		Knowledge k, Map<String, Long> bound, Map<Integer, Integer> standing, Wants.Want x, int swords) {
		World w = k.w();
		Province p = w.provinces[x.where()];
		Map<String, Object> m = x.view(w, swords);
		m.put("where", p.name);
		m.put("place", Ref.ofNullable(Ref.LOCATION, x.end() == Wants.End.CLEAR
				? bound.get("p" + p.id + "/site" + p.lair().causeEvent()) : Long.valueOf(WorldSync.end(bound, p.id))));
		m.put("days", Seasons.roads(k.w(), k.days())[k.place()][x.holder().province()]);
		Realm r = x.holder().realm(w);
		if (r != null) {
			m.put("standing", standing.getOrDefault(r.id, 0));
		}
		Troubles.of(p).stream()
				.filter(t -> x.end() == Wants.End.SETTLE && t.kind() != TroubleKind.FEUD
						&& t.kind().name().equalsIgnoreCase(Id.parse(x.id()).tag()))
				.findFirst().ifPresent(t -> m.put("den",
						p.id == k.place() ? Dens.of(w, p, t).view(w, bound) : Dens.of(w, p, t).said(w, bound)));
		return m;
	}

	/**
	 * Its holder's town or where it is done is the party's; else the trouble, lair, siege or word
	 * must have reached it.
	 */
	private static boolean reached(Knowledge k, Map<Ledger.Key, List<Ledger.Entry>> facts, Wants.Want x) {
		String tag = Id.parse(x.id()).tag();
		Province p = k.w().provinces[x.where()];
		return x.holder().province() == k.place() || x.where() == k.place() || switch (x.end()) {
		case SETTLE ->
			holds(facts, new Ledger.Key(Ledger.Fact.TROUBLE, p.id, TroubleKind.valueOf(tag.toUpperCase()).ordinal()));
		case CLEAR -> k.has(p.lair().causeEvent());
		case SIEGE -> holds(facts, new Ledger.Key(Ledger.Fact.SIEGE, p.id, 0));
		case TELL -> k.has(Integer.parseInt(tag.substring(1)));
		default -> true;
		};
	}

	/** Whether the fact is so as {@code facts} hold it. */
	private static boolean holds(Map<Ledger.Key, List<Ledger.Entry>> facts, Ledger.Key key) {
		List<Ledger.Entry> known = facts.get(key);
		return known != null && known.getLast().value() != World.NONE;
	}
}
