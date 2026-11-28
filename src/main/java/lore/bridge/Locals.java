package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.strategic.model.Dice;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.SeededDice;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Names;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.RpgException;

/**
 * The holders of a town's offices and its hands for hire, computed and not stored (code design
 * stage 6, section 2; stage 7, A5): the same answer every time, a new one when the town changes
 * hands or a term of office ends.
 */
final class Locals {
	static final int TENURE_YEARS = 20, MAX_HANDS = 3, NAME_TRIES = 100;
	static final String BLOCKS = "srd5e:creature/";
	static final List<String> MANNERS = List.of("blunt", "careful", "cheerful", "grasping", "proud", "suspicious",
			"weary", "warm");
	/** What a hand for hire is: a stat block of the installed content. */
	static final List<String> HANDS = List.of("guard", "scout", "tough", "warrior-infantry");
	/** Who a hand for hire was. */
	static final List<String> PASTS = List.of("a levy spearman turned out when the war ended",
			"a caravan guard whose merchant went under", "a poacher tired of running",
			"a lord's huntsman dismissed after a quarrel", "a deserter from a company that lost its captain",
			"a farmer's child whose fields were burned", "a watchman who took a bribe once too often",
			"a drover who learned the sword on the road", "a smith's striker who wanted more than the forge",
			"a pilgrims' guard with no pilgrims left", "a ferry hand who outgrew the river",
			"a debtor working off an old debt");

	/**
	 * An office, or a hand for hire: the stat block of the engine character made for its holder,
	 * the age at taking it and its spread, and what its holder wants when nothing presses.
	 */
	enum Role {
		REEVE("noble", 35, 20, "trade and no surprises"),
		INNKEEPER("commoner", 25, 30, "full beds and no broken furniture"),
		CAPTAIN("guard-captain", 28, 15, "men enough for the wall"),
		SMITH("commoner", 20, 25, "iron and a buyer for it"),
		PRIEST("priest-acolyte", 25, 35, "the dead buried and remembered"),
		ELDER("commoner", 45, 20, "the toll kept and the guild quiet"),
		HEALER("priest-acolyte", 22, 30, "fewer wounded and someone to pay for them"),
		SELLSWORD("guard", 18, 15, "trade and no surprises");

		final String block, calm;
		final int firstAge, ageSpread;

		Role(String block, int firstAge, int ageSpread, String calm) {
			this.block = BLOCKS + block;
			this.firstAge = firstAge;
			this.ageSpread = ageSpread;
			this.calm = calm;
		}
	}

	/**
	 * The holder of an office since {@code since}, or hand {@code index} for hire, whose
	 * {@code past} it is.
	 */
	record Local(Role role, int province, int since, int index, String name, int age, int people, String manner,
			boolean she, String block, String past) {
		/** A reeve in a capital is its steward. */
		String office(World w) {
			Province p = w.provinces[province];
			Realm owner = w.realm(p.owner);
			boolean steward = role == Role.REEVE && owner != null && owner.capital == province;
			return (steward ? "steward" : role.name().toLowerCase()) + " of " + p.name;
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
		Deeds.check(holds(w, p, role), "role", p.name + " has no fort or garrison, so no captain.");
		List<Local> town = town(w, p);
		return role == Role.SELLSWORD ? hands(w, p, town).getFirst() : town.get(role.ordinal());
	}

	/**
	 * A town's officers in role order, each named apart from those before it. A captain is drawn
	 * even where there is none, so that no name moves with a garrison.
	 */
	static List<Local> town(World w, Province p) {
		List<Local> out = new ArrayList<>();
		Arrays.stream(Role.values()).filter(r -> r != Role.SELLSWORD)
				.forEach(r -> out.add(draw(w, p, r, 0, name -> out.stream().anyMatch(l -> l.name.equals(name)))));
		return out;
	}

	/** One to three hands for hire, by the town's own dice, named apart from its officers. */
	static List<Local> hands(World w, Province p, List<Local> town) {
		int count = new SeededDice(
				Objects.hash(w.seed, p.id, Role.SELLSWORD.ordinal(), took(p), since(w, p, Role.SELLSWORD)))
				.d(MAX_HANDS);
		List<Local> out = new ArrayList<>();
		IntStream.rangeClosed(1, count).forEach(i -> out.add(draw(w, p, Role.SELLSWORD, i,
				name -> Stream.concat(town.stream(), out.stream()).anyMatch(l -> l.name.equals(name)))));
		return out;
	}

	/** Every local person of the world: only a name looked up needs them all. */
	static List<Local> all(World w) {
		List<Local> out = new ArrayList<>();
		for (Province p : w.provinces) {
			List<Local> town = p.wild() ? List.of() : town(w, p);
			town.stream().filter(l -> holds(w, p, l.role)).forEach(out::add);
			out.addAll(p.wild() ? List.of() : hands(w, p, town));
		}
		return out;
	}

	/** who: the holder in the views' words; for hands, all of them. */
	static Map<String, Object> view(World w, int province, String role) {
		return Role.SELLSWORD.name().equalsIgnoreCase(role) ? new LinkedHashMap<>(Map.of("hands",
				hands(w, w.provinces[province], town(w, w.provinces[province])).stream().map(l -> who(w, l)).toList()))
				: who(w, of(w, province, role));
	}

	static Map<String, Object> who(World w, Local l) {
		var m = new LinkedHashMap<String, Object>();
		m.put("name", l.name());
		m.put("age", l.age());
		m.put("people", Names.people(l.people()));
		m.put("office", l.office(w));
		m.put("manner", l.manner());
		if (l.past() != null) {
			m.put("is", l.block().substring(BLOCKS.length()));
			m.put("asks", Market.wage(w.provinces[l.province()], Leads.ESCORT_WAGE) + " a day");
			m.put("was", l.past());
		} else {
			m.put("answers_to", answersTo(w, l));
		}
		m.put("in_office", years(w, l) + " years");
		return m;
	}

	/** meet: the holder's engine character, made once and bound, and the holder's panel. */
	static Map<String, Object> meet(Tx tx, long cid, World w, RulesData rules, Local l) {
		var m = new LinkedHashMap<String, Object>();
		m.put("character", People.character(tx, cid, rules, Binds.Kind.LOCAL, l.worldRef(), l.block(), l.name(),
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
	 */
	private static Local draw(World w, Province p, Role role, int index, Predicate<String> taken) {
		int since = since(w, p, role);
		Dice dice = new SeededDice(Objects.hash(w.seed, p.id, role.ordinal(), took(p), since, index));
		String name = Names.person(dice, p.majority());
		for (int tries = 0; taken.test(name) && tries < NAME_TRIES; tries++) {
			name = Names.person(dice, p.majority());
		}
		int age = role.firstAge + dice.d(role.ageSpread) - 1 + (w.month - since) / WorldTuning.MONTHS_PER_YEAR;
		String manner = dice.pick(MANNERS);
		boolean she = dice.d(2) == 1, hand = role == Role.SELLSWORD;
		return new Local(role, p.id, since, index, name, age, p.majority(), manner, she,
				hand ? BLOCKS + dice.pick(HANDS) : role.block, hand ? dice.pick(PASTS) : null);
	}

	/**
	 * The start of the present term: terms of 20 years from the month the owner took the town,
	 * shifted by the town's own number of months and, so that no two offices' terms begin together,
	 * by an even share of a term for each office.
	 */
	private static int since(World w, Province p, Role role) {
		int took = took(p), tenure = TENURE_YEARS * WorldTuning.MONTHS_PER_YEAR;
		int shift = (new SeededDice(Objects.hash(w.seed, p.id, took)).d(tenure) - 1
				+ role.ordinal() * tenure / Role.values().length) % tenure;
		return w.month - took < shift ? took : took + shift + (w.month - took - shift) / tenure * tenure;
	}

	private static int took(Province p) {
		return Math.max(p.ownerSince, 0);
	}

	private static boolean holds(World w, Province p, Role role) {
		return role != Role.CAPTAIN || p.fort > 0 || Ground.bands(w, p.id).stream().anyMatch(b -> b.realm() == p.owner);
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
