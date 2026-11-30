package lore.bridge;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Dice;
import lore.strategic.model.Province;
import lore.strategic.model.SeededDice;
import lore.strategic.model.Terrain;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.shared.Names;
import lore.strategic.troubles.Trouble;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * Where a trouble dens, what it is and what it holds (code design stage 7, A3): computed with its
 * own dice from the world's seed, the province, the kind and the month it began.
 */
final class Dens {
	static final List<Integer> BANDITS = List.of(4, 8, 14), BEASTS = List.of(2, 4, 7);
	static final int PURSE_PER_SEVERITY_SQUARED = 15, CAPTAIN_SEVERITY = 2;
	static final List<String> NUMBERS = List.of("no", "one", "two", "three", "four", "five", "six", "seven", "eight",
			"nine", "ten", "eleven", "twelve", "thirteen", "fourteen");
	static final String BANDIT = Locals.BLOCKS + "bandit", BANDIT_CAPTAIN = Locals.BLOCKS + "bandit-captain";
	private static final Set<PlaceKind> BANDIT_DENS = EnumSet.of(PlaceKind.RUIN, PlaceKind.FALLEN_COURT,
			PlaceKind.BATTLEFIELD);

	/** A creature of the installed content and its name for many. */
	record Beast(String block, String many) {
	}

	static final Beast WOLF = new Beast("wolf", "wolves"), BOAR = new Beast("boar", "boars"),
			BEAR = new Beast("brown-bear", "bears"), HYENA = new Beast("hyena", "hyenas"),
			GOAT = new Beast("giant-goat", "giant goats"), FROG = new Beast("giant-frog", "giant frogs"),
			CROCODILE = new Beast("crocodile", "crocodiles");

	/**
	 * A trouble's den: a site of its province, or else the road toward a neighbour; how many, of
	 * what stat block, led by whom; the gp they hold. A feud's {@code what} names its two houses.
	 */
	record Den(int province, Place site, int toward, String what, int count, String block, String leader, int holds) {
		/** The site with its location ref, the road with its two ends, or a feud's town. */
		String where(World w, Map<String, Long> bound) {
			Province p = w.provinces[province];
			return site != null ? site.name() + " (" + Ref.ofNullable(Ref.LOCATION, bound.get(site.key())) + ")"
					: toward != World.NONE ? "the " + p.terrain.name().toLowerCase() + " road from " + p.name
							+ " toward " + w.provinces[toward].name : p.name;
		}

		/** "8 bandits under Gorrak", "4 wolves", or the feud's houses. */
		String foes() {
			return count == 0 ? what : count + " " + what + (leader == null ? "" : " under " + leader);
		}

		/**
		 * As those who hold the want tell it (code design people, section 3): "eight or so bandits,
		 * at X".
		 */
		String said(World w, Map<String, Long> bound) {
			return (count == 0 ? what : NUMBERS.get(count) + " or so " + what) + ", at " + where(w, bound);
		}

		/**
		 * The den as the band finds it, there; its leader the game master holds until it is seen.
		 */
		Map<String, Object> view(World w, Map<String, Long> bound) {
			var m = new LinkedHashMap<String, Object>();
			m.put("where", where(w, bound));
			m.put("what", what);
			m.put("how_many", count == 0 ? null : count + " " + what);
			m.put("stat_block", block);
			m.put("holds", holds == 0 ? "nothing" : holds + " gp");
			m.put("unseen", leader == null ? null
					: Map.of("led_by", leader + " (" + BANDIT_CAPTAIN + ")", "note", Places.UNSEEN));
			m.values().removeIf(Objects::isNull);
			return m;
		}
	}

	private Dens() {
	}

	static Den of(World w, Province p, Trouble t) {
		Dice dice = new SeededDice(Objects.hash(w.seed, p.id, t.kind().ordinal(), t.since()));
		int s = t.severity();
		if (t.kind() == TroubleKind.FEUD) {
			List<String> h = houses(w, p, t);
			return new Den(p.id, null, World.NONE,
					h.get(0) + " against " + h.get(1) + "; " + h.get(2) + " has the reeve's ear", 0, null, null, 0);
		}
		boolean bandits = t.kind() == TroubleKind.BANDITS;
		List<Place> sites = Ground.places(w, p.id).stream().filter(
				x -> x.cause() != World.NONE && x.since() <= t.since() && (!bandits || BANDIT_DENS.contains(x.kind())))
				.toList();
		Place site = sites.isEmpty() ? null : dice.pick(sites);
		int toward = site != null ? World.NONE : dice.pick(neighbours(w, p));
		if (bandits) {
			String leader = s >= CAPTAIN_SEVERITY ? Names.person(dice, p.majority()) : null;
			return new Den(p.id, site, toward, "bandits", BANDITS.get(s - 1), BANDIT, leader,
					PURSE_PER_SEVERITY_SQUARED * s * s);
		}
		Beast beast = dice.pick(beasts(p.terrain));
		return new Den(p.id, site, toward, beast.many, BEASTS.get(s - 1), Locals.BLOCKS + beast.block, null, 0);
	}

	/** A lair's beasts: the terrain's, as many as its tier gives, in its province. */
	static Den lair(World w, Province p) {
		Dice dice = new SeededDice(Objects.hash(w.seed, p.id, p.lair().monthCreated()));
		Beast beast = dice.pick(beasts(p.terrain));
		return new Den(p.id, null, World.NONE, beast.many, BEASTS.get(Math.min(p.lair().tier(), BEASTS.size()) - 1),
				Locals.BLOCKS + beast.block, null, 0);
	}

	/** The beasts of a terrain, all of the installed content. */
	static List<Beast> beasts(Terrain t) {
		return switch (t) {
		case PLAINS -> List.of(WOLF, HYENA);
		case FOREST -> List.of(WOLF, BOAR);
		case HILLS -> List.of(BOAR, BEAR);
		case MOUNTAINS -> List.of(BEAR, GOAT);
		case MARSH -> List.of(FROG, CROCODILE);
		};
	}

	/** The neighbouring towns, or every neighbour where none has a town. */
	private static List<Integer> neighbours(World w, Province p) {
		List<Integer> towns = Arrays.stream(p.neighbors).sorted().filter(n -> !w.provinces[n].wild()).boxed().toList();
		return towns.isEmpty() ? Arrays.stream(p.neighbors).sorted().boxed().toList() : towns;
	}

	/** A feud's two houses, and the one that has the reeve's ear. */
	static List<String> houses(World w, Province p, Trouble t) {
		Dice dice = new SeededDice(Objects.hash(w.seed, p.id, t.kind().ordinal(), t.since()));
		String a = Names.person(dice, p.majority()), b = Names.person(dice, p.majority());
		// The two houses are named apart, by the rule the town's people are (Locals.near).
		for (int tries = 0; tries < Locals.NAME_TRIES && Locals.near(p.name, b, List.of(a)); tries++) {
			b = Names.person(dice, p.majority());
		}
		return List.of("House " + a, "House " + b, dice.d(2) == 1 ? "House " + a : "House " + b);
	}
}
