package lore.bridge;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.companies.CompaniesTuning;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.people.Succession;
import lore.strategic.shared.Changes;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.protocol.Violation;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * What the party has done to the world (code design stage 3, section 3). A deed is a row, applied
 * to the world once its month has run: at once in play, and at the same point in a rebuild.
 */
final class Deeds {
	static final int MAX_PAY = 2_000, MAX_ROB = 500, MAX_STIR = 20, MAX_SIEGE_MONTHS = 3;
	static final int STANDING_LIMIT = 100, LAIR_STANDING = 5, COIN_PER_STANDING = 100;
	static final int SETTLE_STANDING_PER_SEVERITY = 5, WAGE_STANDING = 1;
	/**
	 * Slaying a realm's person, once its court learns who did it (code design stage 8, section 5).
	 */
	static final int SLAY_STANDING = -10;

	/**
	 * CLEAR_LAIR, EMPTY_SITE and SETTLE are made by resolving a lead, CLAIM by claiming its pay or
	 * an advance (code design stage 5a, section 2), STANDING by a bounty dropped, ASKED and AGREED
	 * by a proposal refused or agreed, SOLD by a find sold (code design wants), BROUGHT by a relic
	 * sold to the one who would have it back (stage 10); the others are the game master's
	 * judgments.
	 */
	enum Kind {
		CLEAR_LAIR, SLAY, PAY, ROB, STIR, SIEGE, EMPTY_SITE, STANDING, SETTLE, CLAIM, TELL, ASKED, AGREED, SOLD, BROUGHT
	}

	/** Whether anyone who lived saw it done, and how the party was known (stage 8, section 5). */
	enum Seen {
		NAMED, STRANGERS, UNSEEN
	}

	private static final Set<Kind> DIRECT = EnumSet.of(Kind.SLAY, Kind.PAY, Kind.ROB, Kind.STIR, Kind.SIEGE, Kind.TELL),
			UNLOGGED = EnumSet.of(Kind.STANDING, Kind.TELL, Kind.ASKED, Kind.AGREED, Kind.SOLD);
	/** The deeds whose witnesses the game master judges; the others are done openly. */
	private static final Set<Kind> JUDGED = EnumSet.of(Kind.SLAY, Kind.ROB, Kind.STIR, Kind.SIEGE);

	/**
	 * {@code target} is a province, a person, a realm or, for EMPTY_SITE, the event that made the
	 * site; the deed adds {@code standing} to the party's standing with {@code realm}. For SETTLE
	 * and CLEAR_LAIR a negative {@code amount} is the bounty {@code realm} owes, a positive one
	 * what the town owes, and {@code standing} what a claim of it adds. A CLAIM's negative amount
	 * leaves {@code realm}'s treasury; its {@code reason} names the payer; a SLAY's, if set, is how
	 * the person died without the party ("was slain", "died"). {@code who} is the player
	 * character's name when the deed was made, {@code day} its day of the month. A TELL's target is
	 * the event told, its amount the province told and its reason the person told, or null. An
	 * ASKED or AGREED deed's amount is the term's figure, its reason the term; a SOLD deed's amount
	 * is a CLAIM's; {@code want} is the want or find a deed was done on.
	 */
	record Deed(Kind kind, int month, int day, int target, int amount, int realm, int standing, String reason,
			TroubleKind trouble, String who, Seen seen, String want) {
		Deed seen(Seen s) {
			return new Deed(kind, month, day, target, amount, realm, standing, reason, trouble, who, s, want);
		}

		Deed on(String id) {
			return new Deed(kind, month, day, target, amount, realm, standing, reason, trouble, who, seen, id);
		}
	}

	private Deeds() {
	}

	/** The deed asked for, in the world's current month; refused with the bound it breaks. */
	static Deed resolve(Tx tx, long cid, World w, int here, Bridge.Act a) {
		Kind kind = kind(a.deed());
		Of of = (target, amount, realm, standing, reason, trouble) -> made(tx, cid, w, kind, target, amount, realm,
				standing, reason, trouble);
		Deed d = switch (kind) {
		case SLAY -> {
			Person p = People.person(w, a.person());
			check(p.exiledFrom != World.NONE || (here != World.NONE && People.where(w, p) == here), "person",
					p.name + " must be in the party's province.");
			Realm r = People.serving(w, p);
			yield of.deed(p.id, 0, r == null ? World.NONE : r.id, SLAY_STANDING, null, null);
		}
		case PAY -> {
			Realm r = realm(w, a.realm());
			int coin = within(a.coin(), "coin", 1, MAX_PAY);
			yield of.deed(r.id, coin, r.id, coin / COIN_PER_STANDING, null, null);
		}
		case ROB -> {
			Realm r = realm(w, a.realm());
			yield of.deed(r.id, -within(a.coin(), "coin", 1, Math.min(MAX_ROB, r.treasury)), World.NONE, 0, null, null);
		}
		case STIR -> {
			check(a.coin() == null, "coin", "stir takes no coin: what the party spent is its own (economy tools).");
			int p = WorldSync.province(tx, cid, w, a.province());
			check(here != World.NONE && (p == here || Arrays.stream(w.provinces[here].neighbors).anyMatch(n -> n == p)),
					"province", "The province must be the party's or a neighbour of it.");
			yield of.deed(p, within(a.amount(), "amount", -MAX_STIR, MAX_STIR), World.NONE, 0, null, null);
		}
		case SIEGE -> {
			Province p = w.provinces[WorldSync.province(tx, cid, w, a.province())];
			check(p.siege != null, "province", p.name + " is not under siege.");
			yield of.deed(p.id, within(a.months(), "months", -MAX_SIEGE_MONTHS, MAX_SIEGE_MONTHS), World.NONE, 0, null,
					null);
		}
		case TELL -> Knowledge.tell(tx, cid, w, here, a);
		default -> throw new IllegalStateException(kind.name());
		};
		return JUDGED.contains(kind) ? d.seen(seen(a)) : d;
	}

	private static Seen seen(Bridge.Act a) {
		check(a.seen() != null, "seen", "Say whether anyone who lived saw it done: seen true or false.");
		boolean named = "company".equalsIgnoreCase(a.knownAs());
		check(!a.seen() || named || "strangers".equalsIgnoreCase(a.knownAs()), "known_as",
				"Seen: say how the party was known, known_as company (by name) or strangers.");
		return !a.seen() ? Seen.UNSEEN : named ? Seen.NAMED : Seen.STRANGERS;
	}

	/**
	 * The deed that resolves a trouble, a lair or a delve, owing what the want gives or the sum
	 * agreed (code design wants, section 3); refused with the bound it breaks.
	 */
	static Deed work(Tx tx, long cid, World w, Leads.Id id, String how) {
		check(how != null && !how.isBlank(), "how", "Say how it was done: fought, driven off, bought off, ...");
		Province p = w.provinces[id.place()];
		if (id.end() == Wants.End.DELVE) {
			int cause = Integer.parseInt(id.about().substring(1));
			check(Ground.places(w, p.id).stream().anyMatch(s -> s.cause() == cause)
					&& rows(tx, cid).stream().noneMatch(d -> d.kind == Kind.EMPTY_SITE && d.target == cause), "lead",
					"That site is not there to empty.");
			return made(tx, cid, w, Kind.EMPTY_SITE, cause, 0, World.NONE, 0, how, null).on(id.toString());
		}
		check(id.end() == Wants.End.SETTLE || id.end() == Wants.End.CLEAR, "lead",
				"Only a trouble, a lair or a site to delve is resolved; wages and word are claimed.");
		Wants.Want want = Wants.find(Knowledge.party(tx, cid), id.toString());
		boolean lair = id.end() == Wants.End.CLEAR;
		check(want != null, "lead", lair ? "There is no lair in " + p.name + "." : "The troubles of " + p.name
				+ " are: " + Troubles.of(p).stream().map(x -> x.kind().name().toLowerCase()).toList() + ".");
		check(!lair || rows(tx, cid).stream()
				.noneMatch(d -> d.kind == Kind.CLEAR_LAIR && d.month == w.month && d.target == p.id), "lead",
				"A lair can be cleared once per province per month.");
		int gp = Bargain.agreed(rows(tx, cid), want.id(), Bargain.Term.RATE, want.gp()),
				owner = w.provinces[id.province()].owner;
		// A trouble's want weighs its severity and one.
		return made(tx, cid, w, lair ? Kind.CLEAR_LAIR : Kind.SETTLE, p.id, want.payer() != null ? -gp : gp, owner,
				owner == World.NONE ? 0 : lair ? LAIR_STANDING : SETTLE_STANDING_PER_SEVERITY * (want.weight() - 1),
				how, lair ? null : TroubleKind.valueOf(id.tag().toUpperCase())).on(want.id());
	}

	/** A deed of the party in the world's current month, on today's day. */
	static Deed made(
		Tx tx, long cid, World w, Kind kind, int target, int amount, int realm, int standing, String reason,
		TroubleKind trouble) {
		int day = (int) (Math.floorMod(GameTime.currentSeq(tx, cid), WorldStore.MINUTES_PER_MONTH)
				/ WorldStore.MINUTES_PER_DAY);
		String who = tx.queryOne(
				"SELECT c.name FROM character c JOIN player_control_assignment a "
						+ "ON a.character_id = c.id WHERE a.campaign_id = ? AND a.active = 1 ORDER BY a.id LIMIT 1",
				cid).map(r -> r.str("name")).orElseThrow(() -> RpgException.notFound("The player character"));
		return new Deed(kind, w.month, day, target, amount, realm, standing, reason, trouble, who, Seen.NAMED, null);
	}

	/** A deed of the kind being resolved, in its month, day and player character. */
	private interface Of {
		Deed deed(int target, int amount, int realm, int standing, String reason, TroubleKind trouble);
	}

	/**
	 * The one place a deed changes the world, in play and in a rebuild alike; every deed but those
	 * UNLOGGED is logged as a Deed event (code design stage 4, section 5). Returns the event's id,
	 * or NONE.
	 */
	static int apply(World w, Deed d) {
		int event = UNLOGGED.contains(d.kind) ? World.NONE : w.log(Traces.of(w, d));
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
		case SETTLE -> Troubles.end(w, w.provinces[d.target], d.trouble, Event.Ending.PARTY, World.NONE);
		case CLAIM, SOLD, BROUGHT -> {
			if (d.realm != World.NONE && d.amount < 0) {
				w.realm(d.realm).treasury += d.amount;
			}
		}
		case EMPTY_SITE, STANDING, TELL, ASKED, AGREED -> {
			// Nothing in the world: these are read from the rows.
		}
		}
		return event;
	}

	/** The campaign's deeds in the order they are applied. */
	static List<Deed> rows(Tx tx, long cid) {
		return tx.query("SELECT * FROM lore_deed WHERE campaign_id = ? ORDER BY month, seq", cid).stream().map(r -> {
			Map<String, Object> p = r.map("payload_json");
			return new Deed(Kind.valueOf(r.str("kind")), r.integer("month"), number(p, "day"), number(p, "target"),
					number(p, "amount"), number(p, "realm"), number(p, "standing"), (String) p.get("reason"),
					p.get("trouble") == null ? null : TroubleKind.valueOf((String) p.get("trouble")),
					(String) p.get("who"),
					// A row from before stage 8 was seen and named.
					p.get("seen") == null ? Seen.NAMED : Seen.valueOf((String) p.get("seen")), (String) p.get("want"));
		}).toList();
	}

	static boolean emptied(Tx tx, long cid, Place place) {
		return Deeds.rows(tx, cid).stream().anyMatch(d -> d.kind == Kind.EMPTY_SITE && d.target == place.cause());
	}

	static void write(Tx tx, long cid, Deed d) {
		long seq = tx.count("SELECT COUNT(*) FROM lore_deed WHERE campaign_id = ? AND month = ?", cid, d.month) + 1;
		var payload = new LinkedHashMap<String, Object>(Map.of("day", d.day, "target", d.target, "amount", d.amount,
				"realm", d.realm, "standing", d.standing, "who", d.who));
		payload.put("reason", d.reason);
		payload.put("trouble", d.trouble == null ? null : d.trouble.name());
		payload.put("seen", d.seen.name());
		payload.put("want", d.want);
		tx.insert("lore_deed", Map.of("campaign_id", cid, "month", d.month, "seq", seq, "kind", d.kind.name(),
				"payload_json", Json.write(payload)));
	}

	/** A deed that moves a realm's standing: work counts once claimed. */
	static boolean counts(Deed d) {
		return d.realm != World.NONE && d.kind != Kind.SETTLE && d.kind != Kind.CLEAR_LAIR;
	}

	/**
	 * A ruler dies by the rule for it, a general or leader by Changes.kill, kin or an exile is
	 * removed.
	 */
	private static void slay(World w, Person p) {
		Realm r = People.serving(w, p);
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

	private static Kind kind(String deed) {
		check(!List.of("settle", "clear_lair", "empty_site", "wage").contains(String.valueOf(deed).toLowerCase()),
				"deed", "Work is no longer recorded directly: take the lead, resolve it where it is done and "
						+ "claim the pay where the payer is (world:ACT take, resolve, claim).");
		check(!"standing".equalsIgnoreCase(deed), "deed",
				"Regard is not set by hand: it changes through deeds and work reported (stage 7, A1.9).");
		return DIRECT.stream().filter(k -> k.name().equalsIgnoreCase(deed)).findFirst()
				.orElseThrow(() -> RpgException.invalidArgument(
						"deed must be take, resolve, claim, propose, sell, meet, describe, slay, pay, rob, stir, "
								+ "siege or tell."));
	}

	/** By name, a part of it only one realm has, or `realm:{id}`; else refused with the nearest. */
	static Realm realm(World w, String ref) {
		return People.realm(w, ref).orElseThrow(() -> Refs.refused("realm", "a realm's name, a part of it or realm:N",
				ref, w.realms.stream().map(r -> r.name).toList()));
	}

	private static int within(Integer value, String param, int min, int max) {
		check(max >= min, param, "there is nothing to take.");
		check(value != null && value >= min && value <= max, param, param + " must be " + min + " to " + max + ".");
		return value;
	}

	static void check(boolean ok, String param, String message) {
		if (!ok) {
			throw RpgException.validation(List.of(new Violation("params." + param, "WORLD_BOUND", message)));
		}
	}

	private static int number(Map<String, Object> payload, String key) {
		return ((Number) payload.get(key)).intValue();
	}
}
