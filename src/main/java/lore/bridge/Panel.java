package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.Predicate;
import lore.ground.Ground;
import lore.strategic.model.Dice;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.SeededDice;
import lore.strategic.model.World;
import lore.strategic.shared.Names;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Relations;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * A person's panel, to speak from: who they are, what they want, know and think of the company, and
 * what they could offer (code design stage 6, section 3).
 */
final class Panel {
	static final int WANTS = 3, OWN_AFFAIRS = 4, REGARD_DEEDS = 3, TREASURY_MONTHS = 3, OFFICER_UNREST = 30,
			OFFICER_DEVASTATION = 30;
	/** What a local person knows by office (code design stage 7, A5). */
	static final int INNKEEPER_NEWS = 12, CAPTAIN_DAYS = 6, CAPTAIN_LINES = 8;

	private Panel() {
	}

	/**
	 * By a name the views show, `person:N`, or a role at {@code place} or the party's place (code
	 * design stage 7, A1.1).
	 */
	static Map<String, Object> of(Tx tx, long cid, World w, String who, String role, String place) {
		Locals.Local l = People.local(tx, cid, w, "who", who, role, place);
		return l != null ? of(tx, cid, w, l) : of(tx, cid, w, Deeds.person(w, who));
	}

	/**
	 * A person of the world: manner and pronoun from the person's id, in the place all their life.
	 */
	static Map<String, Object> of(Tx tx, long cid, World w, Person p) {
		Realm r = People.serving(w, p);
		var who = who(p.name, p.age(w.month), People.office(w, p),
				p.house == World.NONE ? null : w.houses.get(p.house).name(), r);
		boolean leads = r != null && (r.generals.contains(p.id) || r.ruler == p.id && !r.kind.landed());
		List<String> wants = r == null ? List.of() : leads ? leader(w, p, r) : ruler(w, r);
		int place = People.where(w, p);
		List<String> knows = news(tx, cid, w, place, News.NEWS_ITEMS, e -> true);
		if (r != null && (r.ruler == p.id || r.generals.contains(p.id))) {
			knows.addAll(WorldView.lines(w, e -> e.namedRealms().contains(r.id), World.NEVER, OWN_AFFAIRS, false));
		}
		Dice dice = new SeededDice(Objects.hash(w.seed, p.id));
		return panel(tx, cid, w, who, voice(dice.pick(Locals.MANNERS), p.age(w.month), p.age(w.month), dice.d(2) == 1),
				wants, knows, place, r);
	}

	static Map<String, Object> of(Tx tx, long cid, World w, Locals.Local l) {
		Province p = w.provinces[l.province()];
		Realm owner = w.realm(p.owner);
		var who = who(l.name(), l.age(), l.office(w), null, owner);
		if (l.past() != null) {
			who.put("was", l.past());
		}
		List<String> wants = new ArrayList<>(Troubles.of(p).stream().map(t -> switch (t.kind()) {
		case BANDITS -> "the bandits gone";
		case BEASTS -> "the beasts hunted out";
		case FEUD -> "the feud settled";
		}).toList());
		if (p.unrest >= OFFICER_UNREST) {
			wants.add("quiet in the streets");
		}
		if (p.devastation >= OFFICER_DEVASTATION) {
			wants.add("hands and seed");
		}
		if (wants.isEmpty()) {
			wants.add(l.role().calm);
		}
		return panel(tx, cid, w, who, voice(l.manner(), l.age(), Locals.years(w, l), l.she()), wants,
				knows(tx, cid, w, l), l.province(), owner);
	}

	/**
	 * Who, voice, wants, what anyone at {@code place} knows, then what this person knows;
	 * {@code realm}'s regard and the leads it or the town pays for near the party.
	 */
	private static Map<String, Object> panel(
		Tx tx, long cid, World w, Map<String, Object> who, Map<String, Object> voice, List<String> wants,
		List<String> knows, int place, Realm realm) {
		var m = new LinkedHashMap<String, Object>();
		m.put("who", who);
		m.put("voice", voice);
		m.put("wants", wants.subList(0, Math.min(WANTS, wants.size())));
		if (place != World.NONE) {
			m.put("local", local(w, WorldSync.bound(tx, cid), place));
		}
		m.put("knows", knows);
		if (realm != null) {
			m.put("regard", regard(tx, cid, w, realm));
			int here = WorldSync.here(tx, cid);
			String town = place == World.NONE ? "" : w.provinces[place].name;
			List<String> payers = List.of(realm.name, "the town of " + town, "merchants of " + town);
			m.put("can_offer",
					here == World.NONE ? List.of() : Leads
							.of(w, WorldSync.bound(tx, cid), WorldStore.days(tx, cid), here, Leads.DEFAULT_DAYS,
									Deeds.rows(tx, cid))
							.stream().filter(l -> payers.contains(String.valueOf(l.get("who")))).map(l -> l.get("id"))
							.toList());
			m.put("reported_here", place == here && (realm.capital == here || w.provinces[here].owner == realm.id));
		}
		return m;
	}

	private static Map<String, Object> voice(String manner, int age, int years, boolean she) {
		var m = new LinkedHashMap<String, Object>();
		m.put("manner", manner);
		m.put("age", age);
		m.put("in_place", years + " years");
		m.put("pronoun", she ? "she" : "he");
		return m;
	}

	/**
	 * What anyone at {@code place} knows: its troubles and their dens, its sites and their making,
	 * who holds it since when, the roads out (code design stage 7, A5).
	 */
	private static Map<String, Object> local(World w, Map<String, Long> bound, int place) {
		Province p = w.provinces[place];
		Realm owner = w.realm(p.owner);
		var m = new LinkedHashMap<String, Object>();
		m.put("troubles", Places.troubles(w, bound, p));
		m.put("sites", Ground.places(w, place).stream().filter(s -> s.cause() != World.NONE).map(s -> Places.made(w, s))
				.toList());
		m.put("held_by", owner == null ? "no one" : owner.name + " since " + Dates.month(w, Math.max(p.ownerSince, 0)));
		m.put("roads", Places.roads(w, place));
		return m;
	}

	/**
	 * By office: an innkeeper the most far news, a smith what touches war, a priest deaths and
	 * plague, a reeve his realm's affairs, a captain bands and troubles near; others the news.
	 */
	private static List<String> knows(Tx tx, long cid, World w, Locals.Local l) {
		int at = l.province(), owner = w.provinces[at].owner;
		return switch (l.role()) {
		case INNKEEPER -> news(tx, cid, w, at, INNKEEPER_NEWS, e -> true);
		case SMITH -> news(tx, cid, w, at, News.NEWS_ITEMS, e -> e instanceof Event.WarDeclared
				|| e instanceof Event.Battle || e instanceof Event.SiegeWon || e instanceof Event.Peace);
		case PRIEST ->
			news(tx, cid, w, at, News.NEWS_ITEMS, e -> e instanceof Event.LeaderKilled || e instanceof Event.Succession
					|| e instanceof Event.Regency || e instanceof Event.NewHouse || e instanceof Event.Plague);
		case REEVE -> WorldView.lines(w, e -> e.namedRealms().contains(owner), World.NEVER, News.NEWS_ITEMS, false);
		case CAPTAIN -> {
			int[][] days = WorldStore.days(tx, cid);
			Map<String, Long> bound = WorldSync.bound(tx, cid);
			List<Province> near = Arrays.stream(w.provinces).filter(q -> days[at][q.id] <= CAPTAIN_DAYS).toList();
			// Bands on the move, then troubles, then garrisons (stage 7 review).
			List<String> out = new ArrayList<>();
			near.forEach(q -> out.addAll(bands(w, q, false)));
			near.forEach(q -> out.addAll(Places.troubles(w, bound, q)));
			near.forEach(q -> out.addAll(bands(w, q, true)));
			yield out.subList(0, Math.min(CAPTAIN_LINES, out.size()));
		}
		default -> news(tx, cid, w, at, News.NEWS_ITEMS, e -> true);
		};
	}

	private static List<String> bands(World w, Province q, boolean garrisons) {
		return Ground.bands(w, q.id).stream().filter(b -> b.doing().equals("garrison") == garrisons)
				.map(b -> q.name + ": " + Places.band(w, b)).toList();
	}

	/** The news that has reached {@code place}, of the kinds asked for, newest first. */
	private static List<String> news(Tx tx, long cid, World w, int place, int limit, Predicate<Event> which) {
		return place == World.NONE ? new ArrayList<>()
				: new ArrayList<>(
						News.news(w, WorldStore.days(tx, cid), place, GameTime.currentSeq(tx, cid), limit, which)
								.stream().map(n -> (String) n.get("text")).toList());
	}

	private static Map<String, Object> who(String name, int age, String office, String house, Realm realm) {
		var m = new LinkedHashMap<String, Object>();
		m.put("name", name);
		m.put("age", age);
		m.put("office", office);
		m.put("house", house);
		m.put("realm", realm == null ? null : WorldView.realmName(realm));
		m.values().removeIf(v -> v == null);
		return m;
	}

	/** The realm's standing with the party, and the last deeds that moved it. */
	private static Map<String, Object> regard(Tx tx, long cid, World w, Realm r) {
		List<Deeds.Deed> deeds = Deeds.rows(tx, cid);
		List<String> moved = deeds.stream().filter(d -> Deeds.counts(d) && d.realm() == r.id && d.standing() != 0)
				.map(d -> Dates.month(w, d.month()) + " " + d.kind().name().toLowerCase()
						+ (d.reason() == null ? "" : " (" + d.reason() + ")") + ": " + (d.standing() > 0 ? "+" : "")
						+ d.standing())
				.toList();
		var m = new LinkedHashMap<String, Object>();
		m.put("of", r.name);
		m.put("standing", WorldView.Scale.REGARD.of(Deeds.standing(deeds).getOrDefault(r.id, 0)));
		m.put("because", moved.subList(Math.max(0, moved.size() - REGARD_DEEDS), moved.size()));
		return m;
	}

	/** A ruler or kin: a pretender's crown, the war, the throne, coin; else the ambition. */
	private static List<String> ruler(World w, Realm r) {
		List<String> out = new ArrayList<>();
		if (r.pretenderOf != World.NONE) {
			out.add("the crown of " + w.realm(r.pretenderOf).name);
		}
		TreeSet<Integer> enemies = WorldView.enemies(w, r);
		if (!enemies.isEmpty()) {
			out.add("to win the war against " + w.realm(enemies.first()).name);
		}
		if (Realms.wasUneasy(r) || r.regency) {
			out.add("to keep the throne");
		}
		if (r.treasury < TREASURY_MONTHS * r.income) {
			out.add("coin");
		}
		if (out.isEmpty()) {
			out.add(switch (r.ambition) {
			case UNITE -> "to bring " + Names.people(r.people) + " under one crown";
			case RECLAIM -> r.claims.isEmpty() ? "to grow" : "to take back " + w.provinces[r.claims.firstKey()].name;
			case EXPAND, PROSPER -> "to grow";
			});
		}
		return out;
	}

	/** A general or a company's captain: the siege, a hostile band, else to hold their ground. */
	private static List<String> leader(World w, Person p, Realm r) {
		int at = People.where(w, p);
		if (at == World.NONE) {
			return List.of();
		}
		Province here = w.provinces[at];
		List<String> out = new ArrayList<>();
		if (here.siege != null && here.siege.besieger == r.id) {
			out.add("the fall of " + here.name);
		}
		Ground.bands(w, at).stream().filter(b -> Relations.hostile(w, b.realm(), r.id)).findFirst()
				.ifPresent(b -> out.add("to drive off " + WorldView.realmName(w.realm(b.realm()))));
		if (out.isEmpty()) {
			out.add("to hold " + here.name);
		}
		return out;
	}
}
