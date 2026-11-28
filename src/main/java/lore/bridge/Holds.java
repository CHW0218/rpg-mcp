package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lore.ground.Place;
import lore.strategic.model.Dice;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.SeededDice;
import lore.strategic.model.Site;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.Value;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Names;
import lore.strategic.troubles.Troubles;

/**
 * What a site holds and who is in it, read from what made it (code design nature, section 3): coin
 * is the cause's figure times a third to twice by the site's seed; each thing says where it came
 * from and who buys such things. {@code people} is whose the site is.
 */
record Holds(int coin, List<Thing> things, String inIt, int people, List<String> rules) {
	static final int FALLEN_PER_PIECE = 200, FALLEN_PER_GP = 100, GP_PER_PROSPERITY = 20, SACKED_SHARE = 10,
			GP_PER_TIER = 20, DWELLER_UNREST = 40, FACTOR_DIE = 6, FACTOR_DIVISOR = 3;
	/**
	 * What a find is worth (code design wants, section 7): a piece of arms; court plate's share of
	 * the treasury; a vault's goods by its seed.
	 */
	static final int ARMS_GP = 5, PLATE_SHARE = 5, VAULT_GP = 40, VAULT_DIE = 4;
	/**
	 * What a vault's makers left, by a value they honour, and the office that buys it; {P} is the
	 * people.
	 */
	private static final Map<Value, Good> GOODS = new EnumMap<>(Map.ofEntries(
			Map.entry(Value.KIN, new Good("grave goods of a {P} family: rings, combs and a carved cradle", "elder")),
			Map.entry(Value.OATHS, new Good("oath-rings and sworn tablets of the {P}", "priest")),
			Map.entry(Value.THRIFT, new Good("a strongbox of old {P} coin and the scales that weighed it", "elder")),
			Map.entry(Value.VALOUR,
					new Good("arms of {P} make, kept bright for a hero who never came back for them", "smith")),
			Map.entry(Value.PIETY, new Good("a reliquary of the {P} with a saint's bones still in it", "priest")),
			Map.entry(Value.CRAFT, new Good("fine tools of {P} make, still keen", "smith")),
			Map.entry(Value.HOSPITALITY, new Good("feasting cups and a great guest-bowl of the {P}", "innkeeper")),
			Map.entry(Value.LAW, new Good("law-stones carved with {P} judgments", "reeve")),
			Map.entry(Value.FREEDOM, new Good("broken fetters and the banner of a {P} rising", "elder")),
			Map.entry(Value.LINEAGE, new Good("regalia of a {P} line: a circlet and a signet", "elder")),
			Map.entry(Value.CUNNING, new Good("a locked casket of {P} letters in a cipher", "reeve")),
			Map.entry(Value.ENDURANCE,
					new Good("the iron staff and worn mail of a {P} warden who kept a long watch", "smith"))));
	/** What seals a vault, one by its seed. */
	private static final List<String> SEALS = List.of("a door of fitted stone with no handle on this side",
			"a ward that wakes the dead laid to guard it", "a passage flooded to the roof",
			"a lock of turning rings that must be set in the old order", "a stair fallen in, which must be dug clear",
			"a ward of cold fire across the threshold");

	private record Good(String what, String buyer) {
	}

	/**
	 * A thing in the site: what it is and whence, the office that buys it, its worth, whose it was
	 * (NONE), and what they give to have it back: twice its worth, or a relic's sum.
	 */
	record Thing(String what, String buyer, int worth, int claimant, int owed) {
		Thing(String what, String buyer, int worth, int claimant) {
			this(what, buyer, worth, claimant, 2 * worth);
		}

		@Override
		public String toString() {
			return what + "; the " + buyer + " buys such things";
		}
	}

	Map<String, Object> view() {
		var m = new LinkedHashMap<String, Object>();
		m.put("coin", coin == 0 ? "none" : coin + " gp");
		m.put("things", things.stream().map(Thing::toString).toList());
		return m;
	}

	/** Emptied, it holds nothing; who is in it stays. */
	static Holds of(World w, Place site, boolean emptied) {
		Province p = w.provinces[site.province()];
		Event made = w.log.events().get(site.cause());
		Site s = p.sites.stream().filter(x -> x.causeEvent() == site.cause()).findFirst().orElseThrow();
		Dice dice = new SeededDice(Objects.hash(w.seed, site.cause()));
		int factor = dice.d(FACTOR_DIE);
		String year = " in year " + Nature.year(made.month());
		List<Thing> things = new ArrayList<>();
		List<String> rules = new ArrayList<>();
		int figure = 0, people = p.majority();
		String in;
		switch (made) {
		case Event.Battle b -> {
			int pieces = Math.max(1, b.losses() / FALLEN_PER_PIECE);
			String origin = ", from the " + switch (b.outcome()) {
			case ROUT -> "rout";
			case WIN -> "battle";
			case STANDOFF -> "drawn fight";
			} + " at " + p.name + year;
			arms(w, b.loser(), pieces - pieces / 2, origin, things);
			arms(w, b.winner(), pieces / 2, origin, things);
			figure = b.losses() / FALLEN_PER_GP;
			in = beasts(w, p, dice, "scavengers");
		}
		case Event.SiegeWon x -> {
			String taker = w.realm(x.realm()).name;
			figure = s.wealth() * GP_PER_PROSPERITY / (x.sacked() ? SACKED_SHARE : 1);
			things.add(x.sacked()
					? new Thing("what the looters of " + taker + " missed" + year + ": cracked plate, a few tools",
							"smith", figure, World.NONE)
					: new Thing("household goods of " + p.name + ", left when it fell to " + taker + year, "elder",
							figure, World.NONE));
			boolean outlaws = p.unrest >= DWELLER_UNREST
					|| Troubles.of(p).stream().anyMatch(t -> t.kind() == TroubleKind.BANDITS);
			in = outlaws ? "squatters and outlaws" : beasts(w, p, dice, "no one");
		}
		case Event.RealmFell x -> {
			Realm r = w.realm(x.realm());
			people = r.people;
			figure = Math.max(0, s.wealth());
			int kin = r.house == World.NONE ? World.NONE : w.persons.stream().filter(q -> q.alive && q.house == r.house)
					.mapToInt(q -> q.id).findFirst().orElse(World.NONE);
			things.add(new Thing("the court plate of " + r.name + ", left when it fell" + year, "elder",
					figure / PLATE_SHARE, kin));
			in = kin != World.NONE ? "servants still loyal to " + w.houses.get(r.house).name() : "squatters";
			if (kin != World.NONE) {
				rules.add("Those who serve the old house guard it and do not let strangers take its plate.");
			}
		}
		case Event.Plague _ -> {
			figure = s.tier() * GP_PER_TIER;
			things.add(new Thing("the tools and stores of a village left as the plague found it" + year, "elder",
					figure, World.NONE));
			in = "no one living";
			rules.add("The sickness is the hazard: whoever goes in risks it.");
		}
		case Event.Uncovered _ -> {
			people = dice.d(WorldTuning.PEOPLES) - 1;
			figure = s.tier() * GP_PER_TIER;
			Good good = GOODS.get(dice.pick(w.ways[people].honours()));
			in = "no one: the seal is the obstacle";
			rules.add("It is sealed by " + dice.pick(SEALS) + "; it must be opened before anything is taken.");
			int folk = people;
			Realm kept = w.landed().stream().filter(r -> r.people == folk).findFirst().orElse(null);
			things.add(new Thing(good.what.replace("{P}", Names.people(people)) + ", of an older age, uncovered" + year,
					good.buyer, VAULT_GP * dice.d(VAULT_DIE), kept == null ? World.NONE : kept.ruler));
		}
		default -> in = Places.strength(site.tier()) + " of beasts";
		}
		Relics.of(w, site).forEach(r -> things.add(r.thing()));
		in = denning(w, p, site).orElse(in);
		return new Holds(emptied ? 0 : figure * factor / FACTOR_DIVISOR, emptied ? List.of() : things, in, people,
				rules);
	}

	/** "{n} pieces of arms and harness of {people} make{origin}", if any. */
	private static void arms(World w, int realm, int pieces, String origin, List<Thing> out) {
		if (pieces > 0) {
			out.add(new Thing(
					pieces + (pieces == 1 ? " piece" : " pieces") + " of arms and harness of "
							+ Names.people(w.realm(realm).people) + " make" + origin,
					"smith", ARMS_GP * pieces, World.NONE));
		}
	}

	/** The trouble that dens in the site (code design stage 7, A3), if one does. */
	private static Optional<String> denning(World w, Province p, Place site) {
		return Troubles.of(p).stream().filter(t -> site.equals(Dens.of(w, p, t).site()))
				.map(t -> Dens.of(w, p, t).foes() + ", denning here").findFirst();
	}

	/**
	 * The beasts of a beast trouble or lair of the province, or, where the wild is near, of its
	 * terrain drawn by the site's {@code dice}; else {@code otherwise}.
	 */
	private static String beasts(World w, Province p, Dice dice, String otherwise) {
		return Troubles.of(p).stream().filter(t -> t.kind() == TroubleKind.BEASTS).findFirst()
				.map(t -> Dens.of(w, p, t).foes() + ", gone to ground in it")
				.orElse(p.lair() != null ? "beasts out of the lair nearby"
						: Arrays.stream(p.neighbors).anyMatch(n -> w.provinces[n].wild())
								? dice.pick(Dens.beasts(p.terrain)).many() + " down from the wild" : otherwise);
	}
}
