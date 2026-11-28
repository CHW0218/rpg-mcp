package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lore.ground.Ground;
import lore.strategic.model.Dice;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.SeededDice;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Names;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Relations;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Tx;

/**
 * A person's panel, to speak from: who they are, what they want, know and think of the company, and
 * what they could offer (code design stage 6, section 3).
 */
final class Panel {
	static final int WANTS = 3, TALK = 8, ABOUT_EVENTS = 20, REGARD_DEEDS = 3, TREASURY_MONTHS = 3, OFFICER_UNREST = 30,
			OFFICER_DEVASTATION = 30;

	private Panel() {
	}

	/**
	 * By a name the views show, `person:N`, or a role at {@code place} or the party's place (code
	 * design stage 7, A1.1); with {@code about}, only what this person can know of it.
	 */
	static Map<String, Object> of(
		Tx tx, long cid, World w, String who, String role, String place, String about, Integer since) {
		People.Who it = People.who(tx, cid, w, "who", who, role, place);
		return it.local() != null ? of(tx, cid, w, it.local(), about, since)
				: of(tx, cid, w, it.person(), about, since);
	}

	/**
	 * A person of the world: manner and pronoun from the person's id, in the place all their life;
	 * of their realm's court, its ruler holding its treasury.
	 */
	static Map<String, Object> of(Tx tx, long cid, World w, Person p, String about, Integer since) {
		Realm r = People.serving(w, p);
		var who = who(p.name, p.age(w.month), People.office(w, p),
				p.house == World.NONE ? null : w.houses.get(p.house).name(), r);
		boolean leads = r != null && (r.generals.contains(p.id) || r.ruler == p.id && !r.kind.landed());
		List<String> wants = r == null ? List.of() : leads ? leader(w, p, r) : ruler(w, r);
		List<String> closed = r == null ? List.of() : court(w, r);
		if (r != null && r.ruler == p.id) {
			closed.add("the treasury of " + r.name + " holds " + r.treasury + " gp");
		}
		Dice dice = new SeededDice(Objects.hash(w.seed, p.id));
		return panel(tx, cid, w, who, voice(dice.pick(Locals.MANNERS), p.age(w.month), p.age(w.month), dice.d(2) == 1),
				wants, new Mind(People.where(w, p), r == null ? World.NONE : r.id, "person:" + p.id, closed), r, about,
				since);
	}

	/**
	 * A local person; a reeve or captain is of the owner's court and knows the town's troubles and
	 * dens.
	 */
	static Map<String, Object> of(Tx tx, long cid, World w, Locals.Local l, String about, Integer since) {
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
		boolean officer = owner != null && (l.role() == Locals.Role.REEVE || l.role() == Locals.Role.CAPTAIN);
		List<String> closed = officer ? court(w, owner) : new ArrayList<>();
		if (officer) {
			closed.addAll(Places.troubles(w, WorldSync.bound(tx, cid), p));
		}
		return panel(tx, cid, w, who, voice(l.manner(), l.age(), Locals.years(w, l), l.she()), wants,
				new Mind(l.province(), officer ? owner.id : World.NONE, l.worldRef(), closed), owner, about, since);
	}

	/**
	 * Where a person is, the court they are of or NONE, their key for what was told them, and what
	 * is closed to all but them and their court.
	 */
	private record Mind(int place, int court, String key, List<String> closed) {
	}

	/** What is closed to a realm's court: the number of its men. */
	private static List<String> court(World w, Realm r) {
		List<String> out = new ArrayList<>();
		if (!w.armiesOf(r.id).isEmpty()) {
			out.add("the armies of " + r.name + ": "
					+ String.join(", ", w.armiesOf(r.id).stream().map(a -> a.size + " men").toList()));
		}
		return out;
	}

	/**
	 * Who, voice, wants; then what is available where they are (code design stage 8, section 6):
	 * `common`, `talk` and `private`, or only what touches {@code about}; {@code realm}'s regard
	 * and the leads it or the town pays for near the party.
	 */
	private static Map<String, Object> panel(
		Tx tx, long cid, World w, Map<String, Object> who, Map<String, Object> voice, List<String> wants, Mind mind,
		Realm realm, String about, Integer since) {
		var m = new LinkedHashMap<String, Object>();
		m.put("who", who);
		Knowledge k = mind.place == World.NONE ? null : Knowledge.of(tx, cid, mind.place, mind.court, mind.key, false);
		if (about != null) {
			m.put("about", about(w, k, mind, about, since));
			return m;
		}
		m.put("voice", voice);
		m.put("wants", wants.subList(0, Math.min(WANTS, wants.size())));
		if (k != null) {
			m.put("common", common(w, k));
			m.put("talk", k.talk(TALK));
		}
		List<String> closed = new ArrayList<>(k == null ? List.of() : k.closed(TALK));
		closed.addAll(mind.closed);
		m.put("private", closed);
		if (realm != null) {
			m.put("regard", regard(tx, cid, w, realm));
			int here = WorldSync.here(tx, cid);
			String town = mind.place == World.NONE ? "" : w.provinces[mind.place].name;
			List<String> payers = List.of(realm.name, "the town of " + town, "merchants of " + town);
			m.put("can_offer", here == World.NONE ? List.of() : Leads
					.of(Knowledge.party(tx, cid), WorldSync.bound(tx, cid), Leads.DEFAULT_DAYS, Deeds.rows(tx, cid))
					.stream().filter(l -> payers.contains(String.valueOf(l.get("who")))).map(l -> l.get("id"))
					.toList());
			m.put("reported_here",
					mind.place == here && (realm.capital == here || w.provinces[here].owner == realm.id));
		}
		return m;
	}

	/**
	 * The standing facts of their town, its neighbours and their realms, never cut; in a realm's
	 * own towns its treasury and throne in words; the sites of the town and their making.
	 */
	static List<String> common(World w, Knowledge k) {
		Province p = w.provinces[k.place()];
		Set<Integer> provinces = new TreeSet<>(List.of(p.id)), realms = new TreeSet<>();
		Arrays.stream(p.neighbors).forEach(provinces::add);
		provinces.forEach(q -> realms.add(w.provinces[q].owner));
		List<String> out = new ArrayList<>(k.facts(
				(key, value) -> key.fact().province ? provinces.contains(key.a())
						: realms.contains(key.a()) || key.fact() == Ledger.Fact.WAR && realms.contains(key.b()),
				false));
		Realm owner = w.realm(p.owner);
		if (owner != null) {
			out.addAll(Far.words(owner));
		}
		Ground.places(w, p.id).stream().filter(s -> s.cause() != World.NONE).forEach(s -> out.add(Places.made(w, s)));
		return out;
	}

	/**
	 * What this person can know of a province, a realm or a person of the world: the facts as they
	 * hold them, the words and numbers open or closed to them, the events that name it.
	 */
	private static Map<String, Object> about(World w, Knowledge k, Mind mind, String about, Integer since) {
		int province = WorldSync.provinceNamed(w, about);
		Realm realm = province == World.NONE ? People.realm(w, about).orElse(null) : null;
		Person person = province == World.NONE && realm == null ? People.person(w, about) : null;
		String name = province != World.NONE ? w.provinces[province].name : realm != null ? realm.name : person.name;
		List<String> out = new ArrayList<>();
		if (k != null) {
			out.addAll(k.facts(province != World.NONE ? Knowledge.province(province) : realm != null
					? Knowledge.realm(realm.id) : (key, value) -> key.fact() == Ledger.Fact.RULER && value == person.id,
					true));
			if (realm != null && w.provinces[k.place()].owner == realm.id) {
				out.addAll(Far.words(realm));
			}
		}
		out.addAll(mind.closed.stream().filter(l -> l.contains(name)).toList());
		List<String> events = k == null ? List.of() : k
				.naming(e -> e.month() >= (since == null ? 0 : (since - 1) * WorldTuning.MONTHS_PER_YEAR)
						&& (province != World.NONE ? e.namedProvinces().contains(province)
								: realm != null ? e.namedRealms().contains(realm.id)
										: Dates.line(w, e).contains(person.name)))
				.stream().map(Knowledge.Known::said).toList();
		// The answer is cut, not what is known (stage 8 review): newest first, or from a year on.
		List<String> shown = (since == null ? events.reversed() : events).stream().limit(ABOUT_EVENTS).toList();
		out.addAll(shown);
		if (events.size() > shown.size()) {
			out.add("and " + (events.size() - shown.size()) + (since == null ? " older" : " later")
					+ ": ask about with since (a year) or a narrower subject");
		}
		var m = new LinkedHashMap<String, Object>();
		m.put("of", name);
		m.put("knows", out.isEmpty() ? List.of("has heard nothing of " + name) : out);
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
		List<Deeds.Deed> deeds = Knowledge.learned(tx, cid);
		List<String> moved = deeds.stream().filter(d -> d.realm() == r.id && d.standing() != 0)
				.map(d -> Dates.month(w, d.month()) + " " + d.kind().name().toLowerCase()
						+ (d.reason() == null ? "" : " (" + d.reason() + ")") + ": " + (d.standing() > 0 ? "+" : "")
						+ d.standing())
				.toList();
		var m = new LinkedHashMap<String, Object>();
		m.put("of", r.name);
		m.put("standing", WorldView.Scale.REGARD.of(Knowledge.regard(deeds).getOrDefault(r.id, 0)));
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
