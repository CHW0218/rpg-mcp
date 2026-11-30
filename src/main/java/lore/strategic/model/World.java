package lore.strategic.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/** The whole strategic state: one clock, one dice source, one log. */
public final class World {
	/** "No realm", "no province", "no person". */
	public static final int NONE = -1;
	/** A month or year before all others. */
	public static final int NEVER = Integer.MIN_VALUE / 2;

	public final long seed;
	/** The year of the Great Incursion (spec 11.9), or NONE. */
	public final int crisisYear;
	public Dice dice;
	/** The current month; NONE until the first tick. */
	public int month = NONE;
	public final Province[] provinces = new Province[Grid.SIZE];
	/** Every realm ever created; a realm's id is its index. */
	public final List<Realm> realms = new ArrayList<>();
	public final List<Person> persons = new ArrayList<>();
	public final List<House> houses = new ArrayList<>();
	/** Each people's ways, drawn at world generation. */
	public final Ways[] ways = new Ways[WorldTuning.PEOPLES];
	/** Armies in the field, ascending id. */
	public final List<Army> armies = new ArrayList<>();
	/** Wars in progress, ascending id. */
	public final List<War> wars = new ArrayList<>();
	/** The powers of the wild the world was made with, living or not; a power's id is its index. */
	public final List<Power> powers = new ArrayList<>();
	public final TreeSet<String> takenNames = new TreeSet<>();
	/** Names given in place of drawn ones; apart from takenNames, which steers the world's dice. */
	public final TreeSet<String> redrawnNames = new TreeSet<>();
	/** A town's place whose holder was hired away or died, by the holder's key: the month. */
	public final java.util.Map<String, Integer> vacated = new java.util.HashMap<>();
	public final double[] baseline = new double[Good.COUNT];
	public final double[] priceRatio = new double[Good.COUNT];
	public final EventLog log = new EventLog();
	public final Stats stats = new Stats();
	private final List<Realm> living = new ArrayList<>();
	private final List<List<Army>> armiesAt = new ArrayList<>();
	private int nextArmyId;
	private int nextWarId;

	public World(long seed, Dice dice, int crisisYear) {
		this.seed = seed;
		this.dice = dice;
		this.crisisYear = crisisYear;
		for (int i = 0; i < Grid.SIZE; i++) {
			provinces[i] = new Province(i, i % Grid.WIDTH, i / Grid.WIDTH, Grid.neighbors(i));
			armiesAt.add(new ArrayList<>());
		}
		Arrays.fill(priceRatio, 1.0);
	}

	public int year() {
		return Math.floorDiv(Math.max(month, 0), WorldTuning.MONTHS_PER_YEAR) + 1;
	}

	public int monthOfYear() {
		return Math.floorMod(Math.max(month, 0), WorldTuning.MONTHS_PER_YEAR) + 1;
	}

	public Season season() {
		return Season.of(monthOfYear());
	}

	/** The month used to date things made now; world generation counts as month 0. */
	public int now() {
		return Math.max(month, 0);
	}

	/** The realm with this id, or null for NONE. */
	public Realm realm(int id) {
		return id >= 0 && id < realms.size() ? realms.get(id) : null;
	}

	public boolean alive(int id) {
		Realm r = realm(id);
		return r != null && r.alive;
	}

	/** The person with this id, or null for NONE. */
	public Person person(int id) {
		return id >= 0 && id < persons.size() ? persons.get(id) : null;
	}

	public Realm newRealm(RealmKind kind, int people) {
		Realm r = new Realm(realms.size(), kind, people, now());
		realms.add(r);
		living.add(r);
		return r;
	}

	/** Marks a realm dead. Callers clear what it held first (see shared.Changes.endRealm). */
	public void retire(Realm r) {
		r.alive = false;
		living.remove(r);
	}

	public Person newPerson(int people, int ageYears) {
		Person p = new Person(persons.size(), people, now() - ageYears * WorldTuning.MONTHS_PER_YEAR, now());
		persons.add(p);
		return p;
	}

	public War newWar(int attacker, int defender, Cause cause, List<Integer> targets) {
		War w = new War(nextWarId++, attacker, defender, cause, targets, now());
		wars.add(w);
		return w;
	}

	/**
	 * A snapshot of the living realms, ascending id; safe to iterate while realms rise and fall.
	 */
	public List<Realm> living() {
		return new ArrayList<>(living);
	}

	/** A snapshot of the living KINGDOMs and CITYs, ascending id. */
	public List<Realm> landed() {
		List<Realm> out = new ArrayList<>();
		for (Realm r : living) {
			if (r.kind.landed()) {
				out.add(r);
			}
		}
		return out;
	}

	/** A snapshot of the living realms of one kind, ascending id. */
	public List<Realm> living(RealmKind kind) {
		List<Realm> out = new ArrayList<>();
		for (Realm r : living) {
			if (r.kind == kind) {
				out.add(r);
			}
		}
		return out;
	}

	/** The armies standing in a province, ascending id. Do not change it while iterating. */
	public List<Army> armiesAt(int province) {
		return armiesAt.get(province);
	}

	/** A snapshot of the armies of a realm, ascending id. */
	public List<Army> armiesOf(int realm) {
		List<Army> out = new ArrayList<>();
		for (Army a : armies) {
			if (a.realm == realm) {
				out.add(a);
			}
		}
		return out;
	}

	public Army addArmy(int realm, int size, int province) {
		Army a = new Army(nextArmyId++, realm, size, province, now());
		armies.add(a);
		armiesAt.get(province).add(a);
		return a;
	}

	public void removeArmy(Army a) {
		armies.remove(a);
		armiesAt.get(a.province).remove(a);
	}

	public boolean inField(Army a) {
		return armiesAt.get(a.province).contains(a);
	}

	/** Moves an army into a province, keeping that province's list in ascending id. */
	public void moveArmy(Army a, int province) {
		armiesAt.get(a.province).remove(a);
		a.province = province;
		a.arrival = now();
		List<Army> list = armiesAt.get(province);
		int i = 0;
		while (i < list.size() && list.get(i).id < a.id) {
			i++;
		}
		list.add(i, a);
	}

	/** Appends an event and returns its id. */
	public int log(Event e) {
		return log.add(e);
	}
}
