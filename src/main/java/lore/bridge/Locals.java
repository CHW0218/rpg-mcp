package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.strategic.model.Dice;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.SeededDice;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Names;
import lore.strategic.shared.Persons;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.RpgException;

/**
 * The holders of a town's offices and its hands for hire, computed and not stored (code design
 * stage 6, section 2; stage 7, A5): the same answer every time, a new one when the town changes
 * hands or a term of office ends.
 */
final class Locals {
	static final int TENURE_YEARS = 20, NAME_TRIES = 100, OLD_AGE = 60, APART = 3, LIFETIME_YEARS = 80;
	/** The offices whose terms are spread apart; those added later keep the first eight's. */
	static final int SPREAD = 8;
	static final String BLOCKS = "srd5e:creature/";

	/**
	 * An office, or a hand for hire: the stat block of the engine character made for its holder,
	 * the age at taking it and its spread.
	 */
	enum Role {
		REEVE("noble", 35, 20),
		INNKEEPER("commoner", 25, 30),
		CAPTAIN("guard-captain", 28, 15),
		SMITH("commoner", 20, 25),
		PRIEST("priest-acolyte", 25, 35),
		ELDER("commoner", 45, 20),
		HEALER("priest-acolyte", 22, 30),
		MERCHANT("commoner", 30, 25),
		HEAD("noble", 40, 20),
		SELLSWORD("guard", 18, 15);

		final String block;
		final int firstAge, ageSpread;

		Role(String block, int firstAge, int ageSpread) {
			this.block = BLOCKS + block;
			this.firstAge = firstAge;
			this.ageSpread = ageSpread;
		}
	}

	/**
	 * The holder of an office since {@code since}, or hand {@code index} for hire, whose
	 * {@code past} it is, or head {@code index} of a feuding house; {@code apart} is null for three
	 * in four; {@code cause} is what put a hand there, or the house a head leads; {@code mark} the
	 * event that marks an officer or head, or NONE.
	 */
	record Local(Role role, int province, int since, int index, String name, int age, int people, boolean she,
			String block, Mood.Past past, EnumSet<Trait> temper, String apart, String cause, int mark) {
		/** A reeve in a capital is its steward. */
		String office(World w) {
			return word(w) + " of " + w.provinces[province].name;
		}

		/**
		 * "Old {name}" if sixty at taking the place; "{name} the huntsman" from a hand's past; else
		 * "{name} the reeve", even where the town has since become a seat and they its steward.
		 */
		String byname(World w) {
			return age - years(w, this) >= OLD_AGE ? "Old " + name : name + " " + (past != null ? past.byname()
					: role == Role.HEAD ? "of " + cause : "the " + role.name().toLowerCase());
		}

		/**
		 * The first hand of a town is rough: no soldier, and asks half (code design people, section
		 * 1).
		 */
		boolean rough() {
			return role == Role.SELLSWORD && index == 1;
		}

		private String word(World w) {
			Realm owner = w.realm(w.provinces[province].owner);
			boolean steward = role == Role.REEVE && owner != null && owner.capital == province;
			return steward ? "steward" : role == Role.HEAD ? "head of " + cause : role.name().toLowerCase();
		}

		String worldRef() {
			return "local:p" + province + ":" + role.name().toLowerCase() + (index > 0 ? index : "") + ":" + since;
		}
	}

	static final String ROLES = String.join(", ",
			Arrays.stream(Role.values()).map(r -> r.name().toLowerCase()).toList());

	private Locals() {
	}

	/** The role by name ("steward" is the reeve's office in a capital), or empty. */
	static Optional<Role> role(String name) {
		String n = "steward".equalsIgnoreCase(name) ? Role.REEVE.name() : name;
		return Arrays.stream(Role.values()).filter(r -> r.name().equalsIgnoreCase(n)).findFirst();
	}

	/** The present holder of an office, or the first hand for hire. */
	static Local of(World w, int province, String roleName) {
		Role role = role(roleName)
				.orElseThrow(() -> RpgException.invalidArgument("role must be one of " + ROLES + "."));
		Province p = w.provinces[province];
		Deeds.check(!p.wild(), "place", p.name + " is deep wild: no one holds an office there.");
		Deeds.check(holds(w, p, role) && role != Role.HEAD, "role", p.name + " has no " + roleName
				+ ": a captain needs a fort or garrison, a merchant a prosperous town; a head of a house is named.");
		return role == Role.SELLSWORD ? hands(w, p).getFirst() : set(w, p).get(role.ordinal());
	}

	/** The hands for hire of the town. */
	static List<Local> hands(World w, Province p) {
		return set(w, p).stream().filter(l -> l.role() == Role.SELLSWORD).toList();
	}

	/**
	 * The town's officers in role order (a captain and a merchant drawn even where there is none,
	 * so that no name moves with a garrison or trade), then its hands for hire, then the heads of a
	 * feud's two houses, as one set (code design people, section 1).
	 */
	static List<Local> set(World w, Province p) {
		Drawn drawn = new Drawn(w, p);
		List<Local> out = new ArrayList<>();
		Arrays.stream(Role.values()).filter(r -> r.ordinal() < Role.HEAD.ordinal())
				.forEach(r -> out.add(local(w, p, r, 0, since(w, p, r, w.month), List.of(r.block), null, drawn)));
		Hands.of(w, p, drawn.causes())
				.forEach(o -> out.add(local(w, p, o.role(), o.index(),
						o.since() != World.NONE ? Math.max(o.since(), took(p)) : since(w, p, o.role(), w.month),
						o.blocks(), o.cause(), drawn)));
		return out;
	}

	/** What a holder is for the whole of their term; their age at its start. */
	private record Self(String name, int age, boolean she, Mood.Past past, EnumSet<Trait> temper, String apart,
			int mark) {
	}

	/** Read once for a town: names made, its events, those that count, causes, and those drawn. */
	private record Drawn(Map<String, Integer> made, List<Integer> here, List<Integer> lived, List<Integer> causes,
			Map<String, Self> selves) {
		Drawn(World w, Province p) {
			this(new HashMap<>(), IntStream.range(0, w.log.size())
					.filter(i -> w.log.events().get(i).namedProvinces().contains(p.id)).boxed().toList(),
					Nature.lived(w, p), Hands.events(w, p), new HashMap<>());
			w.persons.forEach(x -> made.merge(x.name, x.madeMonth, Math::min));
		}

		/**
		 * Whether one of the name was made a lifetime before {@code since}: the world keeps no
		 * deaths.
		 */
		boolean lived(String name, int since) {
			int at = made.getOrDefault(name, Integer.MAX_VALUE);
			return at <= since && at > since - LIFETIME_YEARS * WorldTuning.MONTHS_PER_YEAR;
		}
	}

	/** The holder of a place for the term begun at {@code since}, as they are now. */
	private static Local local(
		World w, Province p, Role r, int index, int since, List<String> blocks, String cause, Drawn drawn) {
		Self s = self(w, p, r, index, since, drawn);
		return new Local(r, p.id, since, index, s.name(), s.age() + (w.month - since) / WorldTuning.MONTHS_PER_YEAR,
				p.majority(), s.she(), blocks.get(Math.floorMod(s.name().hashCode(), blocks.size())), s.past(),
				s.temper(), s.apart(), cause, s.mark());
	}

	/**
	 * The holder of a place (an office, or hand or head {@code index}) for the term begun at
	 * {@code since}, from that term's own dice, apart only from places begun first, held or not:
	 * one person for the term, and a newcomer gives way (code design sight, section 5; nature 2).
	 */
	private static Self self(World w, Province p, Role r, int index, int since, Drawn drawn) {
		String key = r + ":" + index + ":" + since;
		if (drawn.selves().containsKey(key)) {
			return drawn.selves().get(key);
		}
		List<Self> first = new ArrayList<>();
		for (Role o : Role.values()) {
			int most = o.ordinal() < Role.HEAD.ordinal() ? 0 : o == Role.HEAD ? 2 : Hands.SLOTS;
			for (int i = Math.min(1, most); i <= most; i++) {
				int s = begun(w, p, o, i, since, drawn);
				if (s != World.NONE && (s < since || s == since && (o.compareTo(r) < 0 || o == r && i < index))) {
					first.add(self(w, p, o, i, s, drawn));
				}
			}
		}
		Dice dice = new SeededDice(Objects.hash(w.seed, p.id, r.ordinal(), took(p), since, index));
		List<String> names = first.stream().map(Self::name).toList();
		String name = Names.person(dice, p.majority());
		// Where a people's names run short, apart from the town comes first, then from the world.
		for (int tries = 0; tries < 3 * NAME_TRIES && (names.contains(name) || tries < 2 * NAME_TRIES
				&& (drawn.lived(name, since) || tries < NAME_TRIES && near(p.name, name, names))); tries++) {
			name = Names.person(dice, p.majority());
		}
		int age = r.firstAge + dice.d(r.ageSpread) - 1,
				grown = since - (age - Nature.CHILDHOOD_YEARS) * WorldTuning.MONTHS_PER_YEAR;
		boolean she = dice.d(2) == 1;
		List<Mood.Past> free = r != Role.SELLSWORD ? List.of() : Mood.pasts(Mood.of(w, p, since, drawn.here(), false))
				.stream().filter(x -> first.stream().noneMatch(f -> x.equals(f.past()))).toList();
		Mood.Past past = free.isEmpty() ? null : dice.pick(free);
		EnumSet<Trait> temper = Persons.temper(dice, w.ways[p.majority()]);
		for (int tries = 0; tries < NAME_TRIES && used(first, temper); tries++) {
			temper = Persons.temper(dice, w.ways[p.majority()]);
		}
		Self out = new Self(name, age, she, past, temper, Nature.apart(dice, w.ways[p.majority()], p.majority()),
				r == Role.SELLSWORD ? World.NONE
						: drawn.lived().stream()
								.filter(i -> w.log.events().get(i).month() >= grown
										&& w.log.events().get(i).month() <= since
										&& first.stream().noneMatch(f -> f.mark() == i))
								.findFirst().orElse(World.NONE));
		drawn.selves().put(key, out);
		return out;
	}

	/** When the holder of a place at {@code month} began: a term, or an event; NONE if empty. */
	private static int begun(World w, Province p, Role o, int i, int month, Drawn drawn) {
		int at = o == Role.HEAD ? Hands.feud(w, month, drawn.causes())
				: o == Role.SELLSWORD ? Hands.arose(w, i, month, drawn.causes()) : Integer.MIN_VALUE;
		// A town changing hands begins every term anew, those an event began too.
		return at == Integer.MIN_VALUE ? since(w, p, o, month)
				: at == World.NONE ? at : Math.max(o == Role.HEAD ? at : w.log.events().get(at).month(), took(p));
	}

	/** Every local person of the world: only a name looked up needs them all. */
	static List<Local> all(World w) {
		return Arrays.stream(w.provinces).filter(p -> !p.wild())
				.flatMap(p -> set(w, p).stream().filter(l -> holds(w, p, l.role))).toList();
	}

	/** The nature of a local person, drawn with their town's set. */
	static Nature nature(World w, Local l) {
		List<Local> set = set(w, w.provinces[l.province()]);
		return Nature.of(w, w.provinces[l.province()], set).get(set.indexOf(l));
	}

	/** The province named by {@code place}, or the party's. */
	static int province(Tx tx, long cid, World w, String place) {
		return place == null ? WorldSync.require(WorldSync.here(tx, cid), "The party's province")
				: WorldSync.province(tx, cid, w, place);
	}

	static int years(World w, Local l) {
		return (w.month - l.since()) / WorldTuning.MONTHS_PER_YEAR;
	}

	private static boolean used(List<Self> first, EnumSet<Trait> temper) {
		return first.stream().anyMatch(f -> f.temper().equals(temper));
	}

	/**
	 * Whether the name begins as the town's or one {@code before} does: their first three letters.
	 */
	private static boolean near(String town, String name, List<String> before) {
		String start = name.substring(0, Math.min(APART, name.length()));
		return Stream.concat(Stream.of(town), before.stream())
				.anyMatch(n -> n.regionMatches(true, 0, start, 0, start.length()));
	}

	/**
	 * The start of the term at {@code month}: terms of 20 years from the month the owner took the
	 * town, shifted by the town's own number of months and, so that no two offices' terms begin
	 * together, by an even share of a term for each office.
	 */
	private static int since(World w, Province p, Role role, int month) {
		int took = took(p), tenure = TENURE_YEARS * WorldTuning.MONTHS_PER_YEAR;
		int shift = (new SeededDice(Objects.hash(w.seed, p.id, took)).d(tenure) - 1 + role.ordinal() * tenure / SPREAD)
				% tenure;
		return month - took < shift ? took : took + shift + (month - took - shift) / tenure * tenure;
	}

	private static int took(Province p) {
		return Math.max(p.ownerSince, 0);
	}

	private static boolean holds(World w, Province p, Role role) {
		return role == Role.MERCHANT ? p.prosperity >= Wants.PROSPEROUS : role != Role.CAPTAIN || p.fort > 0
				|| Ground.bands(w, p.id).stream().anyMatch(b -> b.realm() == p.owner);
	}
}
