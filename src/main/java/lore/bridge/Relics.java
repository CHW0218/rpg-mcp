package lore.bridge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.WeakHashMap;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/**
 * What history left lying (code design stage 10, sections 2 and 6): the banner of a company
 * destroyed, the sword of a ruler killed in battle, the seal of a fallen realm, the standard of a
 * horde broken, each held by the site its event made, with that event's chronicle line as its tale
 * and the one who would have it back. Computed from the log and the present world on every call.
 */
final class Relics {
	static final int BASE_GP = 40, GP_PER_HOLDER = 10, SEAL = 2, SALE_SHARE = 5, STANDING = 10;
	static final String BUYER = "elder";

	/** A relic's name, the house and seat whose holders would have it back, its sum's factor. */
	private record Lost(String name, int house, int seat, boolean banner, int factor) {
	}

	/** A relic: its name, and the thing its site holds, named with its tale. */
	record Relic(String name, Holds.Thing thing) {
	}

	/** The relics of each site by the event that made it, for one state of a world. */
	private record Known(int month, int events, Map<Integer, List<Relic>> bySite) {
	}

	/** The relics of each world held, as of its month and log; read under the database lock. */
	private static final Map<World, Known> KNOWN = new WeakHashMap<>();

	/** Something someone would have back: what it is, who, what they give and where it lies. */
	record Sought(String id, String what, int claimant, int owed, String lies) {
	}

	private Relics() {
	}

	/** The relics in the site, computed once for each state of the world. */
	static List<Relic> of(World w, Place site) {
		Known known = KNOWN.get(w);
		if (known == null || known.month() != w.month || known.events() != w.log.size()) {
			Map<Integer, List<Relic>> bySite = new TreeMap<>();
			for (Province p : w.provinces) {
				Ground.places(w, p.id).stream().filter(s -> s.cause() != World.NONE)
						.forEach(s -> bySite.put(s.cause(), made(w, s)));
			}
			known = new Known(w.month, w.log.size(), bySite);
			KNOWN.put(w, known);
		}
		return known.bySite().getOrDefault(site.cause(), List.of());
	}

	private static List<Relic> made(World w, Place site) {
		List<Event> log = w.log.events();
		List<Lost> lost = new ArrayList<>();
		if (log.get(site.cause()) instanceof Event.RealmFell x) {
			Realm r = w.realm(x.realm());
			lost.add(new Lost("the seal of " + r.name, r.house, site.province(), false, SEAL));
		}
		// What fell with the battle is logged after it, in its month, before the next battle there.
		if (log.get(site.cause()) instanceof Event.Battle b) {
			for (int e = site.cause() + 1; e < log.size() && log.get(e).month() == b.month()
					&& !(log.get(e) instanceof Event.Battle o && o.province() == b.province()); e++) {
				int at = e;
				switch (log.get(e)) {
				case Event.LeaderKilled x when x.province() == b.province() && ruled(log, x.person(), at) -> {
					Realm r = w.realm(x.realm());
					lost.add(new Lost("the sword of " + w.person(x.person()).name, w.person(x.person()).house,
							r.alive ? r.capital : World.NONE, false, 1));
				}
				case Event.CompanyLost x when x.province() == b.province() ->
					lost.add(new Lost("the banner of " + w.realm(x.company()).name, World.NONE, World.NONE, true, 1));
				case Event.HordeBroken x when x.horde() == b.winner() || x.horde() == b.loser() ->
					lost.add(new Lost("the standard of " + w.realm(x.horde()).name, World.NONE, World.NONE, false, 1));
				default -> {
				}
				}
			}
		}
		String tale = " (" + Dates.line(w, log.get(site.cause())) + ")";
		int holders = holders(w, site.province(), site.cause());
		return lost.stream().map(l -> {
			int sum = (BASE_GP + GP_PER_HOLDER * holders) * l.factor();
			return new Relic(l.name(), new Holds.Thing(l.name() + tale, BUYER, sum / SALE_SHARE, wanter(w, l), sum));
		}).toList();
	}

	/**
	 * What someone would have back (code design wants, section 7): the band's finds that were
	 * someone's, then each relic still in its site or in the town it was sold to.
	 */
	static List<Sought> sought(World w, Ledger ledger) {
		List<Sought> out = new ArrayList<>(Finds.held(w, ledger).stream().filter(f -> f.claimant() != World.NONE)
				.map(f -> new Sought(f.id(), f.what(), f.claimant(), f.owed(), "The band carries " + f.what() + "."))
				.toList());
		for (Province p : w.provinces) {
			for (Place site : Ground.places(w, p.id)) {
				List<Relic> relics = site.cause() == World.NONE ? List.of() : of(w, site);
				int first = relics.isEmpty() ? 0 : Holds.of(w, site, false).things().size() - relics.size();
				for (int i = 0; i < relics.size(); i++) {
					String id = "e" + site.cause() + "-" + (first + i + 1);
					Deeds.Deed taken = ledger.done.stream().map(Ledger.Done::deed)
							.filter(d -> d.kind() == Deeds.Kind.EMPTY_SITE && d.target() == site.cause()
									|| d.kind() == Deeds.Kind.SOLD && id.equals(d.want()))
							.reduce((a, b) -> b).orElse(null);
					String name = relics.get(i).name();
					String lies = taken == null ? " lies in the " + site.name() + "." : taken.kind() == Deeds.Kind.SOLD
							? " lies in " + w.provinces[taken.target()].name + ", sold to the " + BUYER + " there."
							: null;
					Holds.Thing t = relics.get(i).thing();
					if (lies != null && t.claimant() != World.NONE) {
						out.add(new Sought(id, t.what(), t.claimant(), t.owed(),
								Character.toUpperCase(name.charAt(0)) + name.substring(1) + lies));
					}
				}
			}
		}
		return out;
	}

	/**
	 * Whether the person killed ruled a realm: a successor was seated for them by the next month's
	 * end.
	 */
	private static boolean ruled(List<Event> log, int person, int from) {
		for (int e = from; e < log.size() && log.get(e).month() <= log.get(from).month() + 1; e++) {
			if (switch (log.get(e)) {
			case Event.Succession x -> x.ruler() == person;
			case Event.Regency x -> x.ruler() == person;
			case Event.NewHouse x -> x.ruler() == person;
			default -> false;
			}) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Who would have it back: the ruler of a living realm of its house; else of the realm that
	 * holds its seat; else, for a banner, the captain of a living company; else the richest free
	 * city's ruler, as a collector; NONE if there is none.
	 */
	private static int wanter(World w, Lost l) {
		return w.landed().stream().filter(r -> l.house() != World.NONE && r.house == l.house()).findFirst()
				.or(() -> Optional.ofNullable(l.seat() == World.NONE ? null : w.realm(w.provinces[l.seat()].owner))
						.filter(r -> r.kind.landed()))
				.or(() -> w.living(RealmKind.COMPANY).stream().filter(c -> l.banner()).findFirst())
				.or(() -> w.living(RealmKind.CITY).stream().max(Comparator.comparingInt(r -> r.treasury)))
				.map(r -> r.ruler).orElse(World.NONE);
	}

	/** The realms that took the province after the event, and its owner now. */
	private static int holders(World w, int province, int since) {
		Set<Integer> realms = new TreeSet<>(List.of(w.provinces[province].owner));
		for (Event e : w.log.events().subList(since + 1, w.log.size())) {
			if (e.namedProvinces().contains(province)) {
				realms.add(switch (e) {
				case Event.SiegeWon x -> x.realm();
				case Event.Peace x -> x.winner();
				case Event.EdgeLeft x -> x.to();
				case Event.Defected x -> x.realm();
				case Event.RealmFounded x -> x.realm();
				case Event.HordeSettled x -> x.realm();
				case Event.Partition x -> x.newRealm();
				default -> World.NONE;
				});
			}
		}
		realms.remove(World.NONE);
		return realms.size();
	}
}
