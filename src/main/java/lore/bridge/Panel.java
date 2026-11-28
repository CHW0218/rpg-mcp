package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import lore.ground.Ground;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.report.Chronicle;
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

	private Panel() {
	}

	/** By a name the views show, `person:N`, or the role of a local person at the party's place. */
	static Map<String, Object> of(Tx tx, long cid, World w, String who) {
		return Locals.role(who).isPresent() ? of(tx, cid, w, Locals.of(w, Locals.province(tx, cid, w, null), who))
				: of(tx, cid, w, Deeds.person(w, who));
	}

	static Map<String, Object> of(Tx tx, long cid, World w, Person p) {
		Realm r = People.serving(w, p);
		var who = who(p.name, p.age(w.month), People.office(w, p),
				p.house == World.NONE ? null : w.houses.get(p.house).name(), r);
		boolean leads = r != null && (r.generals.contains(p.id) || r.ruler == p.id && !r.kind.landed());
		List<String> wants = r == null ? List.of() : leads ? leader(w, p, r) : ruler(w, r);
		boolean own = r != null && (r.ruler == p.id || r.generals.contains(p.id));
		return panel(tx, cid, w, who, wants, People.where(w, p), r, own ? r : null);
	}

	static Map<String, Object> of(Tx tx, long cid, World w, Locals.Local l) {
		Province p = w.provinces[l.province()];
		Realm owner = w.realm(p.owner);
		var who = who(l.name(), l.age(), l.office(w), null, owner);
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
			wants.add("trade and no surprises");
		}
		return panel(tx, cid, w, who, wants, l.province(), owner, null);
	}

	/**
	 * What reaches {@code place} by the news rule and the last lines naming {@code ownAffairs};
	 * {@code realm}'s regard; the leads it or the town pays for near the party.
	 */
	private static Map<String, Object> panel(
		Tx tx, long cid, World w, Map<String, Object> who, List<String> wants, int place, Realm realm,
		Realm ownAffairs) {
		int[][] days = WorldStore.days(tx, cid);
		List<String> knows = new ArrayList<>(place == World.NONE ? List.of() : News
				.news(w, days, place, GameTime.currentSeq(tx, cid)).stream().map(n -> (String) n.get("text")).toList());
		if (ownAffairs != null) {
			knows.addAll(
					WorldView.lines(w, e -> e.namedRealms().contains(ownAffairs.id), World.NEVER, OWN_AFFAIRS, false));
		}
		var m = new LinkedHashMap<String, Object>();
		m.put("who", who);
		m.put("wants", wants.subList(0, Math.min(WANTS, wants.size())));
		m.put("knows", knows);
		if (realm != null) {
			m.put("regard", regard(tx, cid, w, realm));
			int here = WorldSync.here(tx, cid);
			String town = place == World.NONE ? "" : w.provinces[place].name;
			List<String> payers = List.of(realm.name, "the town of " + town, "merchants of " + town);
			m.put("can_offer",
					here == World.NONE ? List.of()
							: Leads.of(w, WorldSync.bound(tx, cid), days, here, Leads.DEFAULT_DAYS, Deeds.rows(tx, cid))
									.stream().filter(l -> payers.contains(String.valueOf(l.get("who"))))
									.map(l -> l.get("id")).toList());
			m.put("reported_here", place == here && (realm.capital == here || w.provinces[here].owner == realm.id));
		}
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
		List<Deeds.Deed> deeds = Deeds.rows(tx, cid);
		List<String> moved = deeds.stream().filter(d -> Deeds.counts(d) && d.realm() == r.id && d.standing() != 0)
				.map(d -> Chronicle.date(d.month()) + " " + d.kind().name().toLowerCase()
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
