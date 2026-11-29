package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.strategic.model.Dice;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.SeededDice;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Names;
import lore.strategic.shared.Persons;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.rules.Money;

/**
 * The holders of a town's offices and its hands for hire, computed and not stored (code design
 * stage 6, section 2; stage 7, A5): the same answer every time, a new one when the town changes
 * hands or a term of office ends.
 */
final class Locals {
	static final int TENURE_YEARS = 20, NAME_TRIES = 100, OLD_AGE = 60, APART = 3;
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
	 * in four; {@code cause} is what put a hand there, or the house a head leads.
	 */
	record Local(Role role, int province, int since, int index, String name, int age, int people, boolean she,
			String block, Mood.Past past, EnumSet<Trait> temper, String apart, String cause) {
		/** A reeve in a capital is its steward. */
		String office(World w) {
			return word(w) + " of " + w.provinces[province].name;
		}

		/**
		 * "Old {name}" at sixty; "{name} the huntsman" from a hand's past; else "{name} the reeve".
		 */
		String byname(World w) {
			return age >= OLD_AGE ? "Old " + name : name + " "
					+ (past != null ? past.byname() : role == Role.HEAD ? "of " + cause : "the " + word(w));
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
		return role == Role.SELLSWORD ? hands(w, p).getFirst() : town(w, p).get(role.ordinal());
	}

	/** The hands for hire of the town. */
	static List<Local> hands(World w, Province p) {
		return set(w, p).stream().filter(l -> l.role() == Role.SELLSWORD).toList();
	}

	/**
	 * A town's officers in role order, each drawn apart from those before it. A captain and a
	 * merchant are drawn even where there is none, so that no name moves with a garrison or trade.
	 */
	static List<Local> town(World w, Province p) {
		List<Local> out = new ArrayList<>();
		Arrays.stream(Role.values()).filter(r -> r.ordinal() < Role.HEAD.ordinal())
				.forEach(r -> out.add(draw(w, p, r, 0, out, List.of(), List.of(r.block), null)));
		return out;
	}

	/**
	 * The town's officers, then its hands for hire, then the heads of a feud's two houses, as one
	 * set, each drawn apart from those before (code design people, section 1).
	 */
	static List<Local> set(World w, Province p) {
		List<Local> out = new ArrayList<>(town(w, p));
		List<Mood.Past> pasts = Mood.pasts(Mood.of(w, p));
		for (Hands.Other o : Hands.of(w, p)) {
			int index = (int) out.stream().filter(l -> l.role() == o.role()).count() + 1;
			out.add(draw(w, p, o.role(), index, out, o.role() == Role.SELLSWORD ? pasts : List.of(), o.blocks(),
					o.cause()));
		}
		return out;
	}

	/** Every local person of the world: only a name looked up needs them all. */
	static List<Local> all(World w) {
		return Arrays.stream(w.provinces).filter(p -> !p.wild())
				.flatMap(p -> set(w, p).stream().filter(l -> holds(w, p, l.role))).toList();
	}

	/** who: the holder in the views' words; for hands, those not gone (joined, dead, left). */
	static Map<String, Object> view(World w, int province, String role, java.util.Set<String> gone) {
		Province p = w.provinces[province];
		List<Local> set = set(w, p);
		List<Nature> natures = Nature.of(w, p, set);
		List<Local> shown = Role.SELLSWORD.name().equalsIgnoreCase(role)
				? set.stream().filter(l -> l.role() == Role.SELLSWORD && !gone.contains(l.worldRef())).toList()
				: List.of(of(w, province, role));
		List<Map<String, Object>> out = shown.stream().map(l -> who(w, l, natures.get(set.indexOf(l)))).toList();
		return Role.SELLSWORD.name().equalsIgnoreCase(role) ? new LinkedHashMap<>(Map.of("hands", out))
				: out.getFirst();
	}

	/** The nature of a local person, drawn with their town's set. */
	static Nature nature(World w, Local l) {
		List<Local> set = set(w, w.provinces[l.province()]);
		return Nature.of(w, w.provinces[l.province()], set).get(set.indexOf(l));
	}

	static Map<String, Object> who(World w, Local l, Nature nature) {
		var m = new LinkedHashMap<String, Object>();
		m.put("name", l.name());
		m.put("known_as", l.byname(w));
		m.put("age", l.age());
		m.put("pronoun", l.she() ? "she" : "he");
		m.put("people", Names.people(l.people()));
		m.put("office", l.office(w));
		if (l.past() != null) {
			m.put("is", l.block().substring(BLOCKS.length()));
			m.put("asks", Money.format(Hands.asks(w, l)) + " a day");
		} else {
			m.put("answers_to", answersTo(w, l));
		}
		m.put("in_office", years(w, l) == 1 ? "a year" : years(w, l) + " years");
		m.put("nature", nature.view());
		return m;
	}

	/** meet: the holder's engine character, made once and bound, and the holder's panel. */
	static Map<String, Object> meet(Tx tx, long cid, World w, RulesData rules, Local l) {
		var m = new LinkedHashMap<String, Object>();
		m.put("character", People.character(tx, cid, rules, Binds.Kind.LOCAL, l.worldRef(), l.block(), l.byname(w),
				l.office(w), l.age(), l.province()));
		m.putAll(Panel.of(tx, cid, w, l, null, null));
		return m;
	}

	/** The province named by {@code place}, or the party's. */
	static int province(Tx tx, long cid, World w, String place) {
		return place == null ? WorldSync.require(WorldSync.here(tx, cid), "The party's province")
				: WorldSync.province(tx, cid, w, place);
	}

	static int years(World w, Local l) {
		return (w.month - l.since()) / WorldTuning.MONTHS_PER_YEAR;
	}

	/**
	 * Drawn from its own dice, seeded by the world's seed, the province, the role, the month its
	 * owner took it, the term within that and the hand's number; the world's dice are not touched.
	 * The name is drawn first, apart from the town's and those {@code before} it in their first
	 * three letters (code design sight, section 5); then a stat block of {@code blocks}; then,
	 * apart from those before, a temper and, for a hand, one of the {@code pasts} of the town's
	 * moods (code design nature, section 2).
	 */
	private static Local draw(
		World w, Province p, Role role, int index, List<Local> before, List<Mood.Past> pasts, List<String> blocks,
		String cause) {
		int since = since(w, p, role);
		Dice dice = new SeededDice(Objects.hash(w.seed, p.id, role.ordinal(), took(p), since, index));
		String name = Names.person(dice, p.majority());
		// Apart in three letters while that can be had; never the same name.
		for (int tries = 0; tries < 2 * NAME_TRIES
				&& (tries < NAME_TRIES ? near(p.name, name, before) : used(before, Local::name, name)); tries++) {
			name = Names.person(dice, p.majority());
		}
		int age = role.firstAge + dice.d(role.ageSpread) - 1 + (w.month - since) / WorldTuning.MONTHS_PER_YEAR;
		boolean she = dice.d(2) == 1;
		String block = blocks.size() == 1 ? blocks.getFirst() : dice.pick(blocks);
		List<Mood.Past> free = pasts.stream().filter(x -> !used(before, Local::past, x)).toList();
		Mood.Past past = free.isEmpty() ? null : dice.pick(free);
		EnumSet<Trait> temper = Persons.temper(dice, w.ways[p.majority()]);
		for (int tries = 0; used(before, Local::temper, temper) && tries < NAME_TRIES; tries++) {
			temper = Persons.temper(dice, w.ways[p.majority()]);
		}
		return new Local(role, p.id, since, index, name, age, p.majority(), she, block, past, temper,
				Nature.apart(dice, w.ways[p.majority()], p.majority()), cause);
	}

	private static <T> boolean used(List<Local> before, Function<Local, T> of, T value) {
		return before.stream().anyMatch(l -> value.equals(of.apply(l)));
	}

	/**
	 * Whether the name begins as the town's or as one drawn before it does: their first three
	 * letters.
	 */
	private static boolean near(String town, String name, List<Local> before) {
		String start = name.substring(0, Math.min(APART, name.length()));
		return Stream.concat(Stream.of(town), before.stream().map(Local::name))
				.anyMatch(n -> n.regionMatches(true, 0, start, 0, start.length()));
	}

	/**
	 * The start of the present term: terms of 20 years from the month the owner took the town,
	 * shifted by the town's own number of months and, so that no two offices' terms begin together,
	 * by an even share of a term for each office.
	 */
	private static int since(World w, Province p, Role role) {
		int took = took(p), tenure = TENURE_YEARS * WorldTuning.MONTHS_PER_YEAR;
		int shift = (new SeededDice(Objects.hash(w.seed, p.id, took)).d(tenure) - 1 + role.ordinal() * tenure / SPREAD)
				% tenure;
		return w.month - took < shift ? took : took + shift + (w.month - took - shift) / tenure * tenure;
	}

	private static int took(Province p) {
		return Math.max(p.ownerSince, 0);
	}

	private static boolean holds(World w, Province p, Role role) {
		return role == Role.MERCHANT ? p.prosperity >= Wants.PROSPEROUS : role != Role.CAPTAIN || p.fort > 0
				|| Ground.bands(w, p.id).stream().anyMatch(b -> b.realm() == p.owner);
	}

	/** The reeve and the captain answer to the owner's ruler, the others to the reeve. */
	private static String answersTo(World w, Local l) {
		if (l.role() != Role.REEVE && l.role() != Role.CAPTAIN) {
			Local reeve = of(w, l.province(), Role.REEVE.name());
			return reeve.name() + ", " + reeve.office(w);
		}
		Realm owner = w.realm(w.provinces[l.province()].owner);
		Person ruler = owner == null ? null : w.person(owner.ruler);
		return ruler == null ? "no one" : ruler.name + ", " + People.office(w, ruler);
	}
}
