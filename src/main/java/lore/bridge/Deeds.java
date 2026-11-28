package lore.bridge;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.companies.CompaniesTuning;
import lore.strategic.model.Army;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.people.Succession;
import lore.strategic.report.Chronicle;
import lore.strategic.shared.Changes;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.protocol.Violation;

/**
 * What the party has done to the world (code design stage 3, section 3). A deed is a row, applied
 * to the world once its month has run: at once in play, and at the same point in a rebuild.
 */
final class Deeds {
	static final int MAX_PAY = 2_000, MAX_ROB = 500, MAX_STIR = 20, MAX_SIEGE_MONTHS = 3, MAX_STANDING_DELTA = 20;
	static final int STANDING_LIMIT = 100, LAIR_STANDING = 5, COIN_PER_STANDING = 100;

	enum Kind {
		CLEAR_LAIR, SLAY, PAY, ROB, STIR, SIEGE, EMPTY_SITE, STANDING
	}

	/**
	 * {@code target} is a province, a person, a realm or, for EMPTY_SITE, the event that made the
	 * site; the deed adds {@code standing} to the party's standing with {@code realm}.
	 */
	record Deed(Kind kind, int month, int target, int amount, int realm, int standing, String reason) {
	}

	private Deeds() {
	}

	/** The deed asked for, in the world's current month; refused with the bound it breaks. */
	static Deed resolve(Tx tx, long cid, World w, int here, Bridge.Act a) {
		Kind kind = kind(a.deed());
		return switch (kind) {
		case CLEAR_LAIR -> {
			Province p = w.provinces[Bridge.province(tx, cid, w, a.province())];
			check(p.lair() != null, "province", "There is no lair in " + p.name + ".");
			check(rows(tx, cid).stream().noneMatch(d -> d.kind == kind && d.month == w.month && d.target == p.id),
					"province", "A lair can be cleared once per province per month.");
			yield new Deed(kind, w.month, p.id, 0, p.owner, p.owner == World.NONE ? 0 : LAIR_STANDING, null);
		}
		case SLAY -> {
			Person p = person(w, a.person());
			check(p.exiledFrom != World.NONE || (here != World.NONE && where(w, p) == here), "person",
					p.name + " must be in the party's province.");
			yield new Deed(kind, w.month, p.id, 0, World.NONE, 0, null);
		}
		case PAY -> {
			Realm r = realm(w, a.realm());
			int coin = within(a.coin(), "coin", 1, MAX_PAY);
			yield new Deed(kind, w.month, r.id, coin, r.id, coin / COIN_PER_STANDING, null);
		}
		case ROB -> {
			Realm r = realm(w, a.realm());
			yield new Deed(kind, w.month, r.id, -within(a.coin(), "coin", 1, Math.min(MAX_ROB, r.treasury)), World.NONE,
					0, null);
		}
		case STIR -> {
			int p = Bridge.province(tx, cid, w, a.province());
			check(here != World.NONE && (p == here || Arrays.stream(w.provinces[here].neighbors).anyMatch(n -> n == p)),
					"province", "The province must be the party's or a neighbour of it.");
			yield new Deed(kind, w.month, p, within(a.amount(), "amount", -MAX_STIR, MAX_STIR), World.NONE, 0, null);
		}
		case SIEGE -> {
			Province p = w.provinces[Bridge.province(tx, cid, w, a.province())];
			check(p.siege != null, "province", p.name + " is not under siege.");
			yield new Deed(kind, w.month, p.id, within(a.months(), "months", -MAX_SIEGE_MONTHS, MAX_SIEGE_MONTHS),
					World.NONE, 0, null);
		}
		case EMPTY_SITE -> new Deed(kind, w.month, site(tx, cid, w, a.place()).cause(), 0, World.NONE, 0, null);
		case STANDING -> {
			Realm r = realm(w, a.realm());
			check(a.reason() != null && !a.reason().isBlank(), "reason", "A standing deed needs a reason.");
			yield new Deed(kind, w.month, r.id, 0, r.id,
					within(a.delta(), "delta", -MAX_STANDING_DELTA, MAX_STANDING_DELTA), a.reason());
		}
		};
	}

	/** The one place a deed changes the world, in play and in a rebuild alike. */
	static void apply(World w, Deed d) {
		switch (d.kind) {
		case CLEAR_LAIR -> {
			Province p = w.provinces[d.target];
			p.setLairTier(p.lair().tier() - 1);
			p.addDevastation(-CompaniesTuning.LAIR_CLEAR_DEVASTATION);
		}
		case SLAY -> slay(w, w.person(d.target));
		case PAY, ROB -> w.realm(d.target).treasury += d.amount;
		case STIR -> Changes.unrest(w, w.provinces[d.target], d.amount);
		case SIEGE -> w.provinces[d.target].siege.months = Math.max(0, w.provinces[d.target].siege.months + d.amount);
		case EMPTY_SITE, STANDING -> {
			// Nothing in the world: an emptied site and standing are read from the rows.
		}
		}
	}

	/** What changed, in the views' words. */
	static Map<String, Object> changed(World w, Deed d, int firstEvent, Map<Integer, Integer> standing) {
		var m = new LinkedHashMap<String, Object>();
		m.put("deed", d.kind.name().toLowerCase());
		Province p = d.kind == Kind.CLEAR_LAIR || d.kind == Kind.STIR || d.kind == Kind.SIEGE ? w.provinces[d.target]
				: null;
		m.put("now", switch (d.kind) {
		case CLEAR_LAIR -> (p.lair() == null ? "no lair" : "a lair of tier " + p.lair().tier()) + ", devastation "
				+ WorldView.Scale.DEVASTATION.of(p.devastation);
		case PAY, ROB -> "treasury " + w.realm(d.target).treasury;
		case STIR -> "unrest " + WorldView.Scale.UNREST.of(p.unrest);
		case SIEGE -> "besieged by " + w.realm(p.siege.besieger).name + ", month " + p.siege.months;
		case SLAY, EMPTY_SITE, STANDING -> null;
		});
		m.put("events",
				w.log.events().subList(firstEvent, w.log.size()).stream().map(e -> Chronicle.line(w, e)).toList());
		m.put("standing",
				d.realm == World.NONE ? null : w.realm(d.realm).name + ": " + standing.getOrDefault(d.realm, 0));
		m.values().removeIf(v -> v == null);
		return m;
	}

	/** The campaign's deeds in the order they are applied. */
	static List<Deed> rows(Tx tx, long cid) {
		return tx.query("SELECT * FROM lore_deed WHERE campaign_id = ? ORDER BY month, seq", cid).stream().map(r -> {
			Map<String, Object> p = r.map("payload_json");
			return new Deed(Kind.valueOf(r.str("kind")), r.integer("month"), number(p, "target"), number(p, "amount"),
					number(p, "realm"), number(p, "standing"), (String) p.get("reason"));
		}).toList();
	}

	static void write(Tx tx, long cid, Deed d) {
		long seq = tx.count("SELECT COUNT(*) FROM lore_deed WHERE campaign_id = ? AND month = ?", cid, d.month) + 1;
		var payload = new LinkedHashMap<String, Object>(
				Map.of("target", d.target, "amount", d.amount, "realm", d.realm, "standing", d.standing));
		payload.put("reason", d.reason);
		tx.insert("lore_deed", Map.of("campaign_id", cid, "month", d.month, "seq", seq, "kind", d.kind.name(),
				"payload_json", Json.write(payload)));
	}

	/** Standing by realm: the sum of what the deeds added, clamped. */
	static Map<Integer, Integer> standing(List<Deed> deeds) {
		Map<Integer, Integer> out = new TreeMap<>();
		for (Deed d : deeds) {
			if (d.realm != World.NONE) {
				out.merge(d.realm, d.standing, Integer::sum);
			}
		}
		out.replaceAll((realm, sum) -> Math.clamp(sum, -STANDING_LIMIT, STANDING_LIMIT));
		return out;
	}

	/** Where a person stands: with the army they lead, else at the capital of their realm. */
	static int where(World w, Person p) {
		Army led = w.armies.stream().filter(a -> a.leader == p.id).findFirst().orElse(null);
		Realm serves = serving(w, p);
		return led != null ? led.province : serves != null ? serves.capital : World.NONE;
	}

	/**
	 * A ruler dies by the rule for it, a general or leader by Changes.kill, kin or an exile is
	 * removed.
	 */
	private static void slay(World w, Person p) {
		Realm r = serving(w, p);
		if (r != null && r.ruler == p.id && r.kind.landed()) {
			Succession.rulerDied(w, r);
		} else if (r != null && (r.ruler == p.id || r.generals.contains(p.id))) {
			Changes.kill(w, r, p);
		} else {
			p.alive = false;
			if (r != null) {
				r.kin.remove((Integer) p.id);
			}
		}
	}

	/** The living realm the person rules, leads or serves as general or kin, or null. */
	private static Realm serving(World w, Person p) {
		return w.living().stream().filter(r -> r.ruler == p.id || r.generals.contains(p.id) || r.kin.contains(p.id))
				.findFirst().orElse(null);
	}

	private static Kind kind(String deed) {
		return Arrays.stream(Kind.values()).filter(k -> k.name().equalsIgnoreCase(deed)).findFirst()
				.orElseThrow(() -> RpgException.invalidArgument(
						"deed must be clear_lair, slay, pay, rob, stir, siege, empty_site or standing."));
	}

	/** By name or `person:{id}`; living. */
	private static Person person(World w, String ref) {
		Person p = ref != null && ref.startsWith("person:")
				? w.person(Integer.parseInt(ref.substring("person:".length())))
				: w.persons.stream().filter(x -> x.alive && x.name.equalsIgnoreCase(ref)).findFirst().orElse(null);
		if (p == null || !p.alive) {
			throw RpgException.notFound("Person " + ref);
		}
		return p;
	}

	private static Realm realm(World w, String ref) {
		return Bridge.realm(w, ref).orElseThrow(() -> RpgException.notFound("Realm " + ref));
	}

	/** The site a location ref names. */
	private static Place site(Tx tx, long cid, World w, String ref) {
		int province = Bridge.province(tx, cid, w, ref);
		Long location = Ref.id(ref, Ref.LOCATION);
		Map<String, Long> bound = WorldSync.bound(tx, cid);
		return Ground.places(w, province).stream()
				.filter(p -> p.cause() != World.NONE && location.equals(bound.get(p.key()))).findFirst()
				.orElseThrow(() -> RpgException.notFound("A site at " + ref));
	}

	private static int within(Integer value, String param, int min, int max) {
		check(max >= min, param, "there is nothing to take.");
		check(value != null && value >= min && value <= max, param, param + " must be " + min + " to " + max + ".");
		return value;
	}

	private static void check(boolean ok, String param, String message) {
		if (!ok) {
			throw RpgException.validation(List.of(new Violation("params." + param, "WORLD_BOUND", message)));
		}
	}

	private static int number(Map<String, Object> payload, String key) {
		return ((Number) payload.get(key)).intValue();
	}
}
