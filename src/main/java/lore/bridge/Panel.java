package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.SeededDice;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Names;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.rules.Money;

/**
 * A person's panel, to speak from: who they are, what they want, know and think of the company, and
 * what they could offer (code design stage 6, section 3).
 */
final class Panel {
	static final int TALK = 8, ABOUT_EVENTS = 20, REGARD_DEEDS = 3;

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
	 * A person of the world: pronoun from the person's id; of their realm's court, its ruler
	 * holding its treasury.
	 */
	static Map<String, Object> of(Tx tx, long cid, World w, Person p, String about, Integer since) {
		Realm r = People.serving(w, p);
		var who = who(p.name, p.age(w.month), People.office(w, p),
				p.house == World.NONE ? null : w.houses.get(p.house).name(), r);
		who.put("pronoun", new SeededDice(Objects.hash(w.seed, p.id)).d(2) == 1 ? "she" : "he");
		List<String> closed = r == null ? List.of() : court(w, r);
		if (r != null && r.ruler == p.id) {
			closed.add("the treasury of " + r.name + " holds " + r.treasury + " gp");
		}
		int at = People.where(w, p);
		Map<String, Object> m = panel(tx, cid, w, who, Nature.of(w, p).view(), new Mind(at,
				r == null ? World.NONE : r.id, "person:" + p.id, p.people, closed, new Holder(null, p.id, at)), r,
				about, since);
		if (about == null && r != null && r.kind == RealmKind.COMPANY && r.ruler == p.id) {
			m.put("between_us", Rivals.between(tx, cid, w, r));
		}
		return m;
	}

	/**
	 * A local person; a reeve or captain is of the owner's court and knows the town's troubles and
	 * dens.
	 */
	static Map<String, Object> of(Tx tx, long cid, World w, Locals.Local l, String about, Integer since) {
		Province p = w.provinces[l.province()];
		Realm owner = w.realm(p.owner);
		Nature nature = Locals.nature(w, l);
		var who = who(w, l, nature);
		who.remove("nature");
		who.put("realm", owner == null ? "no realm" : WorldView.realmName(owner));
		boolean officer = owner != null && (l.role() == Locals.Role.REEVE || l.role() == Locals.Role.CAPTAIN);
		List<String> closed = officer ? court(w, owner) : new ArrayList<>();
		if (officer) {
			closed.addAll(Places.troubles(w, WorldSync.bound(tx, cid), p));
		}
		return panel(tx, cid, w, who, nature.view(),
				new Mind(l.province(), officer ? owner.id : World.NONE, l.worldRef(), l.people(), closed, Holder.of(l)),
				owner, about, since);
	}

	/**
	 * Where a person is, the court they are of or NONE, their key for what was told them and was
	 * written of them, their people, what is closed to all but them and their court, and the holder
	 * of wants they are.
	 */
	private record Mind(int place, int court, String key, int people, List<String> closed, Holder holder) {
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
	 * Who, nature and what was written of them, the wants they hold and what they owe the band,
	 * heaviest first (code design wants, section 1); then what is available where they are (stage
	 * 8, section 6): `common`, `talk` and `private`, or only what touches {@code about};
	 * {@code realm}'s regard.
	 */
	private static Map<String, Object> panel(
		Tx tx, long cid, World w, Map<String, Object> who, Map<String, Object> nature, Mind mind, Realm realm,
		String about, Integer since) {
		var m = new LinkedHashMap<String, Object>();
		m.put("who", who);
		Knowledge k = mind.place == World.NONE ? null : Knowledge.of(tx, cid, mind.place, mind.court, mind.key, false);
		if (about != null) {
			m.put("about", about(tx, cid, w, k, mind, about, since));
			return m;
		}
		m.put("nature", nature);
		m.put("written", Flesh.written(tx, cid, w, mind.key, mind.people, mind.place));
		m.put("wants",
				k == null
						? List.of() : Stream
								.of(Wants.of(k, mind.place,
										Things.of(tx, cid, w).stream().filter(t -> t.holder().equals(Things.BAND))
												.toList()),
										Promises.debts(tx, cid, w), Hire.owed(tx, cid, w))
								.flatMap(List::stream).filter(x -> x.holder().equals(mind.holder))
								.sorted(Comparator.comparingInt(Wants.Want::weight).reversed())
								.map(x -> x.view(w, Work.swords(tx, cid))).toList());
		if (k != null) {
			m.put("common", common(w, k));
			m.put("talk", k.talk(TALK));
		}
		List<String> closed = new ArrayList<>(k == null ? List.of() : k.closed(TALK));
		closed.addAll(mind.closed);
		m.put("private", closed);
		m.put("calls_you", k == null ? Name.STRANGERS : Name.of(k));
		if (realm != null) {
			m.put("regard", regard(tx, cid, w, realm));
			int here = WorldSync.here(tx, cid);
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
	 * What this person can know of a province, a realm, a person of the world or a find the band
	 * carries: the facts as they hold them, the words and numbers open or closed to them, the
	 * events that name it, and where the answer points (code design people, section 2). A find's
	 * buyer says what they would give for it.
	 */
	private static Map<String, Object> about(
		Tx tx, long cid, World w, Knowledge k, Mind mind, String about, Integer since) {
		var m = new LinkedHashMap<String, Object>();
		Things.Thing find = Things.of(tx, cid, w).stream().filter(t -> t.holder().equals(Things.BAND))
				.filter(f -> f.id().equalsIgnoreCase(about)).findFirst().orElse(null);
		if (find != null) {
			boolean buys = mind.holder.role() != null && mind.holder.role().name().equalsIgnoreCase(find.buyer());
			m.put("of", find.what());
			m.put("knows",
					buys ? List.of("would give " + se.hirt.mcp.rpg.rules.Money.format(Math.round(find.worth()
							* (double) se.hirt.mcp.rpg.rules.Money.GP * Bridge.price(tx, cid, "VALUABLE").orElse(1)
							/ (Things.known(tx, cid, mind.place, mind.key, find) ? Dealing.KNOWN_STOLEN_SHARE : 1)))
							+ " for it") : List.of());
			m.put("answer", buys ? null : Answer.find(w, mind.place, find));
			m.values().removeIf(v -> v == null);
			return m;
		}
		Answer.Of of = Answer.Of.named(w, about);
		String name = of.name();
		List<String> out = new ArrayList<>();
		if (k != null) {
			out.addAll(k.facts(of.facts(), true));
			if (of.realm() != null && w.provinces[k.place()].owner == of.realm().id) {
				out.addAll(Far.words(of.realm()));
			}
		}
		out.addAll(mind.closed.stream().filter(l -> l.contains(name)).toList());
		List<String> events = k == null ? List.of()
				: k.naming(e -> e.month() >= (since == null ? 0 : (since - 1) * WorldTuning.MONTHS_PER_YEAR)
						&& of.events().test(e)).stream().map(Knowledge.Known::said).toList();
		// The answer is cut, not what is known (stage 8 review): newest first, or from a year on.
		List<String> shown = (since == null ? events.reversed() : events).stream().limit(ABOUT_EVENTS).toList();
		out.addAll(shown);
		if (events.size() > shown.size()) {
			out.add("and " + (events.size() - shown.size()) + (since == null ? " older" : " later")
					+ ": ask about with since (a year) or a narrower subject");
		}
		m.put("of", name);
		m.put("knows", out);
		m.put("answer", k == null ? Answer.NONE : Answer.of(k, of, !out.isEmpty()));
		return m;
	}

	private static Map<String, Object> who(String name, int age, String office, String house, Realm realm) {
		var m = new LinkedHashMap<String, Object>();
		m.put("name", name);
		m.put("age", Say.count(age, "year") + " old");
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
				.map(d -> Dates.day(w, d.month(), d.day()) + ":" + (d.band() ? " the band" : "") + d.text() + " "
						+ (d.standing() > 0 ? "+" : "") + d.standing())
				.toList();
		var m = new LinkedHashMap<String, Object>();
		m.put("of", r.name);
		m.put("standing", WorldView.Scale.REGARD.word(Knowledge.regard(deeds).getOrDefault(r.id, 0)));
		m.put("because", moved.subList(Math.max(0, moved.size() - REGARD_DEEDS), moved.size()));
		return m;
	}

	/** meet: the holder's engine character, made once and bound, and the holder's panel. */
	static Map<String, Object> meet(Tx tx, long cid, World w, RulesData rules, Locals.Local l) {
		var m = new LinkedHashMap<String, Object>();
		m.put("character", People.character(tx, cid, rules, Binds.Kind.LOCAL, l.worldRef(), l.block(), l.byname(w),
				l.office(w), l.age(), l.province()));
		m.putAll(of(tx, cid, w, l, null, null));
		return m;
	}

	/** who: the holder in the views' words; for hands, those not gone (joined, dead, left). */
	static Map<String, Object> view(World w, int province, String role, java.util.Set<String> gone) {
		Province p = w.provinces[province];
		List<Locals.Local> set = Locals.set(w, p);
		List<Nature> natures = Nature.of(w, p, set);
		List<Locals.Local> shown = Locals.Role.SELLSWORD.name().equalsIgnoreCase(role)
				? set.stream().filter(l -> l.role() == Locals.Role.SELLSWORD && !gone.contains(l.worldRef())).toList()
				: List.of(Locals.of(w, province, role));
		List<Map<String, Object>> out = shown.stream().map(l -> who(w, l, natures.get(set.indexOf(l)))).toList();
		return Locals.Role.SELLSWORD.name().equalsIgnoreCase(role) ? new LinkedHashMap<>(Map.of("hands", out))
				: out.getFirst();
	}

	static Map<String, Object> who(World w, Locals.Local l, Nature nature) {
		var m = new LinkedHashMap<String, Object>();
		m.put("name", l.name());
		m.put("known_as", l.byname(w));
		m.put("age", Say.count(l.age(), "year") + " old");
		m.put("pronoun", l.she() ? "she" : "he");
		m.put("people", Names.people(l.people()));
		m.put("office", l.office(w));
		if (l.role() == Locals.Role.SELLSWORD) {
			m.put("is", l.block().substring(Locals.BLOCKS.length()));
			m.put("asks", Money.format(Hands.asks(w, l)) + " a day");
		} else {
			m.put("answers_to", answersTo(w, l));
		}
		m.put("in_office", "for " + (Locals.years(w, l) == 1 ? "a year" : Say.count(Locals.years(w, l), "year")));
		m.put("nature", nature.view());
		return m;
	}

	/** The reeve and the captain answer to the owner's ruler, the others to the reeve. */
	private static String answersTo(World w, Locals.Local l) {
		if (l.role() != Locals.Role.REEVE && l.role() != Locals.Role.CAPTAIN) {
			Locals.Local reeve = Locals.of(w, l.province(), Locals.Role.REEVE.name());
			return reeve.name() + ", " + reeve.office(w);
		}
		Realm owner = w.realm(w.provinces[l.province()].owner);
		Person ruler = owner == null ? null : w.person(owner.ruler);
		return ruler == null ? "no one" : ruler.name + ", " + People.office(w, ruler);
	}
}
