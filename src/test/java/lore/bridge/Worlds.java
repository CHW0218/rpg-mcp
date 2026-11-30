package lore.bridge;

import java.util.List;
import java.util.Map;
import lore.strategic.model.Person;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Database;

/** The campaign's world and ledger as the bridge holds them, for the engine's tests. */
public final class Worlds {
	private Worlds() {
	}

	/** A month as a view names it. */
	public static String month(World w, int month) {
		return Dates.month(w, month);
	}

	/** The state as last built for the campaign. */
	public static Map<String, Object> now(long cid) {
		return Now.BUILT.get(cid).now();
	}

	/** The realm's regard for the band as known at its court, as a figure. */
	public static int standing(Database db, long cid, String realm) {
		return db.read(tx -> {
			lore.strategic.model.Realm r = Deeds.realm(WorldStore.world(tx, cid), realm);
			return Knowledge.regard(Knowledge.learned(Far.known(tx, cid, r.capital))).getOrDefault(r.id, 0);
		});
	}

	public static World world(Database db, long cid) {
		return db.read(tx -> WorldStore.world(tx, cid));
	}

	/**
	 * A local person whose name a living person of the world bears elsewhere: their province,
	 * office and name, and where the other stands; or null.
	 */
	public static String[] namesake(World w) {
		for (Locals.Local l : Locals.all(w)) {
			for (Person p : w.persons) {
				if (p.alive && p.name.equals(l.name()) && People.where(w, p) != l.province()) {
					return new String[] {String.valueOf(l.province()), l.office(w), l.name(),
							String.valueOf(People.where(w, p))};
				}
			}
		}
		return null;
	}

	/** The age of the present holder of the office in the province. */
	public static int age(World w, int province, String role) {
		return Locals.of(w, province, role).age();
	}

	/** The month the holder of the office took it. */
	public static int since(World w, int province, String role) {
		return Locals.of(w, province, role).since();
	}

	/** The pasts of the province's hands for hire, in order. */
	public static List<String> pasts(World w, int province) {
		return Locals.hands(w, w.provinces[province]).stream().filter(l -> l.past() != null).map(l -> l.past().text())
				.toList();
	}

	/** Whether the road into the province has nothing to say: no hooks. */
	public static boolean quiet(World w, int province) {
		return hooks(w, province).isEmpty();
	}

	/** What would stop a journey into the province, sites unvisited. */
	public static List<String> hooks(World w, int province) {
		return Places.hooks(w, Map.of(), province, site -> false);
	}

	/** The ledger's entries and the deeds noted in it, in words. */
	public static String ledger(Database db, long cid) {
		return db.read(tx -> WorldStore.ledger(tx, cid).entries + " " + WorldStore.ledger(tx, cid).done);
	}

	/** The rules in dealings of the holder of the office in the province. */
	public static List<String> rules(World w, int province, String role) {
		return Nature.rules(Locals.of(w, province, role).temper());
	}

	/**
	 * The names of the local people of the world, by their key (which holds their term's start).
	 */
	public static Map<String, String> locals(World w) {
		Map<String, String> out = new java.util.TreeMap<>();
		Locals.all(w).forEach(l -> out.put(l.worldRef(), l.name()));
		return out;
	}

	/** The rules in dealings of a temper. */
	public static List<String> rules(java.util.Set<lore.strategic.model.Trait> temper) {
		return Nature.rules(temper);
	}

	/** A thing in a site: the office that buys it, its worth and whose it was (NONE). */
	public record Thing(String buyer, int worth, int claimant) {
	}

	/** The site's things. */
	public static List<Thing> things(World w, lore.ground.Place site) {
		return Holds.of(w, site, false).things().stream().map(t -> new Thing(t.buyer(), t.worth(), t.claimant()))
				.toList();
	}

	/**
	 * A relic as its site holds it: its find's id, what it is, who would have it back, for how
	 * much.
	 */
	public record Relic(lore.ground.Place site, String id, String what, int claimant, int owed) {
	}

	/** The relics of the world, site by site. */
	public static List<Relic> relics(World w) {
		return java.util.Arrays.stream(w.provinces).flatMap(p -> lore.ground.Ground.places(w, p.id).stream())
				.filter(s -> s.cause() != World.NONE)
				.flatMap(s -> Relics.of(w, s).stream().map(Relics.Relic::thing)
						.map(t -> new Relic(s, "e" + s.cause() + "-" + (Holds.of(w, s, false).things().indexOf(t) + 1),
								t.what(), t.claimant(), t.owed())))
				.toList();
	}

	/**
	 * A hand for hire: name, stat block, cause (their mark), rules in dealings, what they ask a day
	 * in cp.
	 */
	public record Hand(String name, String block, String cause, List<String> rules, long asks) {
	}

	public static List<Hand> hands(World w, int province) {
		return Locals.hands(w, w.provinces[province]).stream()
				.map(h -> new Hand(h.name(), h.block(), h.cause(), Nature.rules(h.temper()), Hands.asks(w, h)))
				.toList();
	}

	/**
	 * Whether strangers led by a captain of level 1 with {@code cp} could hire the hand: what they
	 * ask for the days they can afford, at most a month, does not lean unwilling.
	 */
	public static boolean hireable(World w, int province, int index, long cp) {
		Locals.Local h = Locals.hands(w, w.provinces[province]).get(index);
		int days = (int) Math.min(30, cp / Hands.asks(w, h));
		boolean abler = List.of("scout", "tough").contains(h.block().substring(Locals.BLOCKS.length()));
		return days > 0 && Hire.grounds(Consent.Grounds.of(Consent.Attitude.INDIFFERENT), w, h, Hands.asks(w, h), days,
				abler, null, cp).leans() != Consent.Lean.UNWILLING;
	}

	/** Road days between every two provinces this month, as leads and views give them. */
	public static int[][] roads(World w) {
		return Seasons.roads(w, lore.ground.Ground.days(w));
	}

	/** Where a person of the world stands. */
	public static int where(World w, int person) {
		return People.where(w, w.person(person));
	}

	/** Every word of the names of persons, houses, realms, towns and local people of the world. */
	public static java.util.Set<String> named(World w) {
		java.util.Set<String> out = new java.util.TreeSet<>();
		java.util.stream.Stream
				.of(w.persons.stream().map(p -> p.name), w.houses.stream().map(h -> h.name()),
						w.realms.stream().map(r -> r.name), java.util.Arrays.stream(w.provinces).map(p -> p.name),
						Locals.all(w).stream().map(Locals.Local::name))
				.flatMap(s -> s).forEach(n -> out.addAll(List.of(n.split(" "))));
		return out;
	}

	/** A trouble's foes as its den names them: a feud's two houses, a band and its leader. */
	public static String foes(World w, int province, lore.strategic.troubles.Trouble t) {
		return Dens.of(w, w.provinces[province], t).foes();
	}

	/** The leads of the campaign's world as known at a town, within the road days. */
	public static List<Map<String, Object>> leads(Database db, long cid, int town, int days) {
		return db.read(tx -> Leads.of(Knowledge.of(tx, cid, town, World.NONE, null, true), WorldSync.bound(tx, cid),
				days, Work.swords(tx, cid), Binds.met(tx, cid)));
	}

	/** Whether the realm's treasury is thin, as what a want gives reads it. */
	public static boolean thin(World w, int realm) {
		return Far.thin(w.realm(realm));
	}

	/** The heads of a feuding province's two houses, by name. */
	public static List<String> heads(World w, int province) {
		return Locals.set(w, w.provinces[province]).stream().filter(l -> l.role() == Locals.Role.HEAD)
				.map(Locals.Local::name).toList();
	}

	/** The band's work on {@code quest} done here, as a deed that ends its cause marks it. */
	public static void done(Database db, long cid, String quest) {
		db.mutate(Database.Mutation.of("test_work_done", cid, "done-" + quest, "GM", Map.of()), tx -> {
			Promises.Work x = Promises.of(tx, cid).stream().filter(q -> q.quest().equals(quest)).findFirst()
					.orElseThrow();
			Promises.set(tx, cid, new Promises.Work(x.quest(), x.want(), x.status(), x.cp(), x.paid(), x.payer(),
					x.from(), x.standing(), x.event(), WorldSync.here(tx, cid)), "ACCEPTED");
			return Map.of();
		});
	}
}
