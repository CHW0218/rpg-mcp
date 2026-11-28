package lore.ground;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Site;
import lore.strategic.model.Terrain;
import lore.strategic.model.World;

/** The ground as a view of the strategic state (code design stage 2, section 2). */
public final class Ground {
	private Ground() {
	}

	/**
	 * The town (none in the deep wild), the fort if any, then the sites in order. A site's key
	 * carries the id of the event that made it, which no other site shares, so keys do not shift
	 * when sites are removed.
	 */
	public static List<Place> places(World w, int province) {
		Province p = w.provinces[province];
		String prefix = "p" + province + "/";
		List<Place> out = new ArrayList<>();
		if (!p.wild()) {
			out.add(new Place(prefix + "town", PlaceKind.TOWN, province, p.name, p.prosperity, 0, World.NONE));
		}
		if (p.fort > 0) {
			out.add(new Place(prefix + "fort", PlaceKind.FORT, province, name(PlaceKind.FORT, p), p.fort, 0,
					World.NONE));
		}
		for (Site s : p.sites) {
			PlaceKind kind = kind(s);
			out.add(new Place(prefix + "site" + s.causeEvent(), kind, province, name(kind, p), s.tier(),
					s.monthCreated(), s.causeEvent()));
		}
		return out;
	}

	/** One per pair of neighbouring provinces, lower id first. */
	public static List<Route> routes(World w) {
		List<Route> out = new ArrayList<>();
		for (Province p : w.provinces) {
			for (int n : p.neighbors) {
				if (n > p.id) {
					out.add(new Route(p.id, n, days(p.terrain, w.provinces[n].terrain)));
				}
			}
		}
		return out;
	}

	/** Road days between every two provinces, by the shortest path over the routes. */
	public static int[][] days(World w) {
		int n = w.provinces.length;
		int[][] d = new int[n][n];
		for (int i = 0; i < n; i++) {
			// Half the largest int: a sum of two such stays positive. The grid is connected.
			Arrays.fill(d[i], Integer.MAX_VALUE / 2);
			d[i][i] = 0;
		}
		for (Route r : routes(w)) {
			d[r.from()][r.to()] = r.days();
			d[r.to()][r.from()] = r.days();
		}
		for (int k = 0; k < n; k++) {
			for (int i = 0; i < n; i++) {
				for (int j = 0; j < n; j++) {
					d[i][j] = Math.min(d[i][j], d[i][k] + d[k][j]);
				}
			}
		}
		return d;
	}

	/**
	 * The provinces on the shortest road after {@code from}, ending with {@code to}: at each step
	 * the lowest-id neighbour that stays on a shortest path.
	 */
	public static List<Integer> path(World w, int[][] days, int from, int to) {
		List<Integer> out = new ArrayList<>();
		for (int at = from; at != to;) {
			int here = at;
			at = Arrays.stream(w.provinces[here].neighbors).sorted()
					.filter(n -> leg(w, here, n) + days[n][to] == days[here][to]).findFirst().orElseThrow();
			out.add(at);
		}
		return out;
	}

	/** The road days between two neighbouring provinces. */
	public static int leg(World w, int a, int b) {
		return days(w.provinces[a].terrain, w.provinces[b].terrain);
	}

	/** Minutes from the province's town, or its region where it has none, to a place in it. */
	public static int minutesFromTown(World w, Place place) {
		Terrain t = w.provinces[place.province()].terrain;
		return place.kind() == PlaceKind.FORT ? GroundTuning.FORT_MINUTES : GroundTuning.PATH_MINUTES
				+ GroundTuning.PATH_MINUTES_PER_LEVEL * (days(t, t) - GroundTuning.ROUTE_DAYS);
	}

	/** The armies standing in a province, ascending id. */
	public static List<Band> bands(World w, int province) {
		List<Band> out = new ArrayList<>();
		for (Army a : w.armiesAt(province)) {
			Person leader = w.person(a.leader);
			out.add(new Band(a.realm, a.id, province, a.size, leader == null ? "" : leader.name, doing(w, a)));
		}
		return out;
	}

	private static String name(PlaceKind kind, Province p) {
		return kind.label + " of " + p.name;
	}

	private static PlaceKind kind(Site s) {
		return switch (s.kind()) {
		case RUIN -> PlaceKind.RUIN;
		case BATTLEFIELD -> PlaceKind.BATTLEFIELD;
		case LAIR -> PlaceKind.LAIR;
		case VAULT -> PlaceKind.VAULT;
		case FALLEN_COURT -> PlaceKind.FALLEN_COURT;
		case PLAGUE_VILLAGE -> PlaceKind.OTHER;
		};
	}

	private static int days(Terrain a, Terrain b) {
		boolean rough = GroundTuning.ROUGH.contains(a) || GroundTuning.ROUGH.contains(b);
		boolean mountains = a == Terrain.MOUNTAINS || b == Terrain.MOUNTAINS;
		return GroundTuning.ROUTE_DAYS + (rough ? GroundTuning.ROUGH_DAYS : 0)
				+ (mountains ? GroundTuning.MOUNTAIN_DAYS : 0);
	}

	private static String doing(World w, Army a) {
		Province p = w.provinces[a.province];
		if (a.hasOrders()) {
			return "marching to " + w.provinces[a.destination].name;
		}
		if (p.siege != null && p.siege.besieger == a.realm) {
			return "besieging";
		}
		if (p.owner == a.realm) {
			return "garrison";
		}
		if (p.controller == a.realm) {
			return "holding";
		}
		return w.realm(a.realm).kind == RealmKind.HORDE ? "raiding" : "idle";
	}
}
