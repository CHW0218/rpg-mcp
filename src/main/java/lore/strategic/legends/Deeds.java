package lore.strategic.legends;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import lore.strategic.model.Age;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Grid;
import lore.strategic.model.Person;
import lore.strategic.model.Power;
import lore.strategic.model.PowerEvents;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Rounding;
import lore.strategic.model.Season;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Armies;
import lore.strategic.shared.BattleMath;
import lore.strategic.shared.BattleResult;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Names;
import lore.strategic.shared.CompanyRoster;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Relations;

/**
 * The powers of the wild: their making (code design legends, section 2) and what they do in their
 * waking years, in the five deeds (section 3).
 */
public final class Deeds {
	/** Stat blocks of the installed rules, by Rank, then by Terrain. */
	private static final List<List<List<String>>> CREATURES = List.of(
			List.of(List.of("adult-blue-dragon", "purple-worm"), List.of("fire-giant", "adult-red-dragon"),
					List.of("adult-green-dragon", "hydra"), List.of("hydra", "adult-black-dragon"),
					List.of("adult-red-dragon", "roc", "storm-giant")),
			List.of(List.of("manticore", "chimera"), List.of("hill-giant", "ettin"), List.of("ettin", "troll"),
					List.of("troll", "green-hag"), List.of("wyvern", "manticore")));

	private Deeds() {
	}

	/**
	 * Greats, then lessers, in unowned deep wild; greats apart, as many as fit; lessers may share.
	 */
	public static void make(World w) {
		List<Province> wild = Arrays.stream(w.provinces).filter(p -> p.wild() && p.owner == World.NONE).toList();
		int greats = LegendsTuning.GREAT_BASE + w.dice.d(LegendsTuning.GREAT_DIE);
		int lessers = LegendsTuning.LESSER_BASE + w.dice.d(LegendsTuning.LESSER_DIE);
		for (int i = 0; i < greats + lessers; i++) {
			Power.Rank rank = i < greats ? Power.Rank.GREAT : Power.Rank.LESSER;
			List<Province> may = wild.stream().filter(p -> rank == Power.Rank.LESSER
					|| w.powers.stream().noneMatch(o -> Grid.distance(o.lair, p.id) < LegendsTuning.GREAT_APART))
					.toList();
			if (!may.isEmpty()) {
				make(w, rank, w.dice.pick(may));
			}
		}
	}

	/** Creature by terrain, name of the wild, temper as a person's; asleep for a whole sleep. */
	private static void make(World w, Power.Rank rank, Province lair) {
		String creature = w.dice.pick(CREATURES.get(rank.ordinal()).get(lair.terrain.ordinal()));
		Power p = new Power(w.powers.size(), rank, creature, Names.person(w, WorldTuning.WILD_PEOPLE), lair.id,
				Persons.temper(w.dice, w.ways[WorldTuning.WILD_PEOPLE]), LegendsTuning.MIGHT[rank.ordinal()]);
		sleep(w, p);
		w.powers.add(p);
	}

	/** Yearly, ascending id: a power wakes for 3 to 10 years or falls asleep. */
	public static void yearly(World w) {
		for (Power p : w.powers) {
			if (p.alive && w.now() >= Math.max(p.asleepUntil, p.sleepsAt)) {
				if (p.sleepsAt <= p.asleepUntil) {
					p.sleepsAt = w.now() + years(w, LegendsTuning.WAKE_MIN, LegendsTuning.WAKE_MAX, 1);
				} else {
					sleep(w, p);
				}
			}
		}
	}

	/**
	 * Monthly, each deed at a twelfth of its yearly chance: an awake power pays and harms, a
	 * sleeping one recovers might; either may be hunted in its lair, never in winter.
	 */
	public static void monthly(World w) {
		for (Power p : w.powers) {
			if (!p.alive) {
				continue;
			}
			if (!p.awake(w.now())) {
				int full = LegendsTuning.MIGHT[p.rank.ordinal()];
				p.might = Math.min(full, p.might + full / LegendsTuning.RECOVERY_MONTHS[p.rank.ordinal()]);
			} else {
				deeds(w, p);
			}
			if (w.season() != Season.WINTER) {
				hunted(w, p, LegendsTuning.HUNT_SEASON[w.season().ordinal()] / WorldTuning.MONTHS_PER_YEAR);
			}
		}
	}

	/** An awake power's month: it pays and may harm. */
	private static void deeds(World w, Power p) {
		if (p.tributeFrom != World.NONE && w.dice.chance(1.0 / WorldTuning.MONTHS_PER_YEAR)) {
			paid(w, p);
		}
		List<Province> targets = targets(w, p);
		if (!targets.isEmpty()
				&& w.dice.chance(LegendsTuning.RAID_CHANCE[p.rank.ordinal()] / WorldTuning.MONTHS_PER_YEAR)) {
			harm(w, p, w.dice.pick(targets));
		}
	}

	/** Sleeps for its rank's span from now, long if content. */
	private static void sleep(World w, Power p) {
		int[] span = LegendsTuning.SLEEP_YEARS[p.rank.ordinal()];
		p.asleepUntil = w.now()
				+ years(w, span[0], span[1], LegendsTuning.SLEEP_TEMPER[Persons.side(p.temper, Trait.CONTENT)]);
	}

	private static int years(World w, int least, int most, double factor) {
		return (int) ((least - 1 + w.dice.d(most - least + 1)) * factor) * WorldTuning.MONTHS_PER_YEAR;
	}

	/**
	 * Land of a realm paying it no tribute within its reach (a step more if bold), nearest first.
	 */
	public static List<Province> targets(World w, Power p) {
		int reach = LegendsTuning.REACH[p.rank.ordinal()] + (p.temper.contains(Trait.BOLD) ? 1 : 0);
		return Arrays.stream(w.provinces)
				.filter(t -> Grid.distance(p.lair, t.id) <= reach && w.alive(t.owner) && w.realm(t.owner).kind.landed()
						&& t.owner != p.tributeFrom)
				.sorted(Comparator.comparingInt(t -> Grid.distance(p.lair, t.id))).toList();
	}

	/** The tribute is paid each year, or broken when the treasury cannot pay it. */
	private static void paid(World w, Power p) {
		Realm r = w.realm(p.tributeFrom);
		if (r.alive && r.treasury >= LegendsTuning.TRIBUTE) {
			r.treasury -= LegendsTuning.TRIBUTE;
			p.hoard += LegendsTuning.TRIBUTE;
		} else {
			p.tributeFrom = World.NONE;
			w.log(new PowerEvents.Tribute(w.now(), p.id, r.id, false));
		}
	}

	/**
	 * Harm, coin (twice if grasping), by chance a thing; named for a thing, a tenth or a capital.
	 * Tribute after two harms in ten years, unless either is proud or one was broken in twenty.
	 */
	public static void harm(World w, Power p, Province t) {
		Realm owner = w.realm(t.owner);
		t.damage(LegendsTuning.DAMAGE[p.rank.ordinal()]);
		t.addProsperity(-1);
		Changes.unrest(w, t, LegendsTuning.UNREST);
		int coin = (int) (Math.max(0, owner.treasury) * LegendsTuning.TAKE_SHARE
				* LegendsTuning.TAKE_TEMPER[Persons.side(p.temper, Trait.GRASPING)]);
		boolean named = coin > 0 && coin >= LegendsTuning.NAMED_SHARE * owner.treasury || t.id == owner.capital;
		owner.treasury -= coin;
		p.hoard += coin;
		PowerEvents.Thing thing = w.dice.chance(LegendsTuning.THING_CHANCE) ? thing(owner, t) : null;
		w.log(new PowerEvents.Raided(w.now(), p.id, t.id, owner.id, coin, named || thing != null));
		if (thing != null) {
			p.things.add(w.log(new PowerEvents.ThingTaken(w.now(), p.id, t.id, owner.id, thing, owner.house)));
		}
		if (p.tributeFrom == World.NONE && Collections.frequency(harmed(w, p), owner.id) >= 2
				&& !p.temper.contains(Trait.PROUD) && Persons.side(w, owner, Trait.PROUD) != 0
				&& recent(w, p, PowerEvents.Tribute.class, LegendsTuning.GRUDGE_YEARS).stream()
						.noneMatch(x -> !x.begun() && x.realm() == owner.id)) {
			p.tributeFrom = owner.id;
			w.log(new PowerEvents.Tribute(w.now(), p.id, owner.id, true));
		}
	}

	/** A capital's regalia, a fort's banner, a rich town's bell, or the keys of its gate. */
	private static PowerEvents.Thing thing(Realm owner, Province t) {
		return t.id == owner.capital ? PowerEvents.Thing.REGALIA : t.fort > 0 ? PowerEvents.Thing.BANNER
				: t.prosperity >= LegendsTuning.RICH ? PowerEvents.Thing.BELL : PowerEvents.Thing.KEYS;
	}

	/** The power's events of a kind in the last years, most recent first. */
	private static <E extends Event.Legend> List<E> recent(World w, Power p, Class<E> kind, int years) {
		List<E> out = new ArrayList<>();
		List<Event> log = w.log.events();
		int since = w.now() - years * WorldTuning.MONTHS_PER_YEAR;
		for (int i = log.size() - 1; i >= 0 && log.get(i).month() > since; i--) {
			if (kind.isInstance(log.get(i)) && kind.cast(log.get(i)).power() == p.id) {
				out.add(kind.cast(log.get(i)));
			}
		}
		return out;
	}

	/** The living realms it harmed in the last ten years, most recent first, once for each harm. */
	private static List<Integer> harmed(World w, Power p) {
		return recent(w, p, PowerEvents.Raided.class, LegendsTuning.TRIBUTE_YEARS).stream()
				.map(PowerEvents.Raided::realm).filter(w::alive).toList();
	}

	/**
	 * Hunters that drove it back last month fight it again, as armies that hold the field do; else
	 * the host of the realm it harmed last, at peace and paying no tribute, or for its bounty an
	 * idle company near the lair; none begins a hunt of it twice in ten years.
	 */
	private static void hunted(World w, Power p, double share) {
		List<Integer> harmed = harmed(w, p);
		if (harmed.isEmpty()) {
			return;
		}
		Realm realm = w.realm(harmed.getFirst());
		List<PowerEvents.Hunted> hunts = recent(w, p, PowerEvents.Hunted.class, LegendsTuning.HUNT_YEARS);
		if (!hunts.isEmpty() && hunts.getFirst().end() == PowerEvents.Hunt.ON && hunts.getFirst().month() == w.now() - 1
				&& w.alive(hunts.getFirst().realm())) {
			go(w, p, w.realm(hunts.getFirst().realm()), realm);
			return;
		}
		Predicate<Realm> free = r -> hunts.stream().noneMatch(x -> x.realm() == r.id);
		List<Realm> companies = CompanyRoster.idleWithin(w, p.lair, LegendsTuning.COMPANY_DAYS).stream().filter(free)
				.toList();
		if (realm.id != p.tributeFrom && realm.manpower > 0 && free.test(realm) && !Relations.atWar(w, realm)
				&& w.dice.chance(LegendsTuning.HOST_HUNT[p.rank.ordinal()] * share)) {
			go(w, p, realm, realm);
		} else if (!companies.isEmpty() && w.dice.chance(LegendsTuning.COMPANY_HUNT * share * companies.size())) {
			go(w, p, companies.getFirst(), realm);
		}
	}

	/** A company with its army and captain, or a realm's host under its ruler. */
	private static void go(World w, Power p, Realm hunters, Realm harmed) {
		Army army = CompanyRoster.army(w, hunters);
		if (hunters.kind == RealmKind.COMPANY && army != null) {
			Person captain = w.person(army.leader);
			fight(w, p, hunters, harmed, army, army.size, captain == null ? 0 : captain.mil);
		} else if (hunters.kind != RealmKind.COMPANY && hunters.manpower > 0) {
			fight(w, p, hunters, harmed, null, Math.min(hunters.manpower, LegendsTuning.HOST_MEN),
					w.person(hunters.ruler).mil);
		}
	}

	/**
	 * A battle (the rule of armies) of the hunters against its might and skill in its lair; each
	 * side loses as an army does. It dies at no might, or routed below a fifth of its full might;
	 * left awake below half it goes to sleep, else a wrathful one harms the harmed realm's nearest
	 * land.
	 */
	public static void fight(World w, Power p, Realm hunters, Realm harmed, Army army, int men, int mil) {
		int full = LegendsTuning.MIGHT[p.rank.ordinal()];
		BattleResult result = BattleMath.fight(w.dice, men, mil, p.might,
				LegendsTuning.SKILL[p.rank.ordinal()] + w.provinces[p.lair].terrain.defence());
		int losses = Rounding.loss(men, result.attackerLoss());
		p.might -= Rounding.loss(p.might, result.defenderLoss());
		List<PowerEvents.Hunted> last = recent(w, p, PowerEvents.Hunted.class, 1);
		PowerEvents.Hunted on = last.isEmpty() || last.getFirst().end() != PowerEvents.Hunt.ON
				|| last.getFirst().realm() != hunters.id ? null : last.getFirst();
		int months = on == null ? 1 : on.months() + 1, fallen = losses + (on == null ? 0 : on.losses());
		if (p.might <= 0 || result == BattleResult.ATTACKER_ROUTS && p.might < full * LegendsTuning.DEATH_SHARE) {
			slain(w, p, hunters, harmed, months, fallen);
		} else {
			boolean spent = losses >= (army != null ? army.size : hunters.manpower);
			PowerEvents.Hunt end = !result.attackerWon() ? PowerEvents.Hunt.DRIVEN_OFF
					: spent ? PowerEvents.Hunt.DESTROYED
							: Season.of(w.monthOfYear() % WorldTuning.MONTHS_PER_YEAR + 1) == Season.WINTER
									? PowerEvents.Hunt.WINTER : PowerEvents.Hunt.ON;
			w.log(new PowerEvents.Hunted(w.now(), p.id, hunters.id, p.lair, months, fallen, end));
		}
		if (army != null) {
			Armies.lose(w, army, losses);
		} else {
			hunters.manpower -= losses;
		}
		if (p.awake(w.now()) && p.might < full * LegendsTuning.SLEEP_SHARE) {
			sleep(w, p);
		} else if (p.awake(w.now())) {
			Realms.owned(w, harmed.id).stream().filter(t -> p.temper.contains(Trait.WRATHFUL))
					.min(Comparator.comparingInt(t -> Grid.distance(p.lair, t.id))).ifPresent(t -> harm(w, p, t));
		}
	}

	/**
	 * Its death, which leaves its lair a vault holding its hoard; a company is paid the harmed
	 * realm's bounty, a tenth more for each year it stood.
	 */
	private static void slain(World w, Power p, Realm hunters, Realm harmed, int months, int fallen) {
		Age before = Age.of(w);
		p.alive = false;
		p.tributeFrom = World.NONE;
		int slain = w.log(new PowerEvents.Slain(w.now(), p.id, hunters.id, p.lair, months, fallen));
		w.provinces[p.lair]
				.addSite(new Site(SiteKind.VAULT, LegendsTuning.HOARD_TIER[p.rank.ordinal()], w.now(), slain, p.hoard));
		if (hunters != harmed) {
			int since = w.log.events().stream()
					.filter(e -> e instanceof PowerEvents.Raided x && x.power() == p.id && x.realm() == harmed.id)
					.findFirst().orElseThrow().month();
			int bounty = (int) (LegendsTuning.BOUNTY
					* (1 + LegendsTuning.BOUNTY_GROWTH * ((w.now() - since) / WorldTuning.MONTHS_PER_YEAR)));
			bounty = Math.min(bounty, Math.max(0, harmed.treasury));
			harmed.treasury -= bounty;
			hunters.treasury += bounty;
		}
		Age after = Age.of(w);
		if (after != before) {
			int survivor = w.powers.stream().filter(o -> o.alive && o.rank == Power.Rank.GREAT).findFirst()
					.map(o -> o.id).orElse(World.NONE);
			w.log(new PowerEvents.AgeTurned(w.now(), before, after, p.id, hunters.id,
					after == Age.ONE ? survivor : World.NONE));
		}
	}
}
