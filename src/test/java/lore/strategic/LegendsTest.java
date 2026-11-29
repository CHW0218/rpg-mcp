package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import lore.strategic.gen.WorldGen;
import lore.strategic.legends.Deeds;
import lore.strategic.legends.LegendsTuning;
import lore.strategic.model.Age;
import lore.strategic.model.Event;
import lore.strategic.model.Power;
import lore.strategic.model.PowerEvents;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;

/** Code design legends, sections 2 to 4: the powers of the wild and the Ages. */
class LegendsTest {
	/** The lair is one step from the town, on plains. */
	private static final int LAIR = 2, TOWN = 10;

	private static Power power(Fixture f, Power.Rank rank, Trait ... temper) {
		Power p = new Power(f.w.powers.size(), rank, "hydra", "Gorrak", LAIR, EnumSet.noneOf(Trait.class),
				LegendsTuning.MIGHT[rank.ordinal()]);
		p.temper.addAll(List.of(temper));
		p.sleepsAt = Integer.MAX_VALUE;
		f.w.powers.add(p);
		return p;
	}

	private static Realm town(Fixture f) {
		Realm r = f.kingdom(0, TOWN);
		r.treasury = 1000;
		return r;
	}

	private static Event last(Fixture f) {
		return f.w.log.events().getLast();
	}

	@Test
	void aRaidDevastatesAndTakesATwentiethOfTheTreasuryATenthIfGrasping() {
		int[] taken = {50, 100, 25};
		Trait[][] tempers = {{}, {Trait.GRASPING}, {Trait.OPEN_HANDED}};
		for (int i = 0; i < taken.length; i++) {
			Fixture f = new Fixture();
			Realm r = town(f);
			Power p = power(f, Power.Rank.GREAT, tempers[i]);
			Deeds.harm(f.w, p, f.province(TOWN));
			Province town = f.province(TOWN);
			assertEquals(25.0, town.devastation);
			assertEquals(Fixture.PROSPERITY - 1, town.prosperity);
			assertEquals(10.0, town.unrest);
			assertEquals(1000 - taken[i], r.treasury);
			assertEquals(taken[i], p.hoard);
			assertEquals(new PowerEvents.Raided(0, p.id, TOWN, r.id, taken[i], true), last(f));
		}
	}

	/** A capital's regalia, a fort's banner, a rich town's bell, else the keys of the gate. */
	@Test
	void whatItTakesDependsOnTheTown() {
		PowerEvents.Thing[] things = PowerEvents.Thing.values();
		for (int i = 0; i < things.length; i++) {
			Fixture f = new Fixture();
			Realm r = f.kingdom(0, TOWN, 3);
			Province town = f.province(i == 0 ? TOWN : 3);
			town.fort = i == 1 ? 1 : 0;
			town.prosperity = i == 2 ? 9 : Fixture.PROSPERITY;
			Power p = power(f, Power.Rank.GREAT);
			f.dice.draws(0.01);
			Deeds.harm(f.w, p, town);
			assertEquals(new PowerEvents.ThingTaken(0, p.id, town.id, r.id, things[i], r.house), last(f));
			assertEquals(List.of(f.w.log.size() - 1), p.things);
			assertFalse(f.w.log.events().get(0).minor(), "a raid that took a thing is named");
		}
	}

	/** Not a capital, nothing taken and a twentieth of the treasury: a minor raid. */
	@Test
	void aRaidOfNoNoteIsMinor() {
		Fixture f = new Fixture();
		Realm r = f.kingdom(0, TOWN, 3);
		r.treasury = 1000;
		Deeds.harm(f.w, power(f, Power.Rank.GREAT), f.province(3));
		assertTrue(last(f).minor());
	}

	@Test
	void aRealmHarmedTwiceInTenYearsPaysTributeUnlessThePowerOrTheRulerIsProud() {
		for (int i = 0; i < 3; i++) {
			Fixture f = new Fixture();
			Realm r = town(f);
			Power p = power(f, Power.Rank.GREAT, i == 1 ? new Trait[] {Trait.PROUD} : new Trait[] {});
			if (i == 2) {
				f.w.person(r.ruler).temper.add(Trait.PROUD);
			}
			Deeds.harm(f.w, p, f.province(TOWN));
			assertEquals(World.NONE, p.tributeFrom, "once is not enough");
			Deeds.harm(f.w, p, f.province(TOWN));
			assertEquals(i == 0 ? r.id : World.NONE, p.tributeFrom);
		}
	}

	@Test
	void tributeIsPaidInADrawnMonthAndSparesTheRealmUntilTheTreasuryCannotPay() {
		Fixture f = new Fixture();
		Realm r = town(f);
		Power p = power(f, Power.Rank.GREAT);
		p.tributeFrom = r.id;
		f.dice.draws(0);
		Deeds.monthly(f.w);
		assertEquals(970, r.treasury);
		assertEquals(30, p.hoard);
		assertTrue(f.w.log.events().isEmpty(), "no raid on the realm that pays");
		r.treasury = 10;
		f.dice.draws(0);
		Deeds.monthly(f.w);
		assertEquals(new PowerEvents.Tribute(0, p.id, r.id, false), f.w.log.events().getFirst());
		assertEquals(World.NONE, p.tributeFrom);
		Deeds.harm(f.w, p, f.province(TOWN));
		Deeds.harm(f.w, p, f.province(TOWN));
		assertEquals(World.NONE, p.tributeFrom, "not offered again within twenty years");
	}

	@Test
	void aSleepingPowerDoesNothing() {
		Fixture f = new Fixture();
		Realm r = town(f);
		Power p = power(f, Power.Rank.GREAT);
		p.asleepUntil = 1;
		p.might = 1000;
		f.dice.draws(0, 0, 0);
		Deeds.monthly(f.w);
		assertTrue(f.w.log.events().isEmpty());
		assertEquals(1000, r.treasury);
		assertEquals(1000 + 1800 / 720, p.might, "asleep it regains its might over sixty years");
	}

	/** Wakes for 3 + d8 - 1 years; a lesser sleeps 2 + d9 - 1, twice as long if content. */
	@Test
	void aPowerWakesForYearsAndAContentOneSleepsTwiceAsLong() {
		Fixture f = new Fixture();
		Power waking = power(f, Power.Rank.GREAT);
		waking.sleepsAt = 0;
		f.dice.rolls(5);
		Deeds.yearly(f.w);
		assertEquals(7 * 12, waking.sleepsAt);
		Fixture g = new Fixture();
		Power content = power(g, Power.Rank.LESSER, Trait.CONTENT);
		content.sleepsAt = 12;
		g.w.month = 12;
		g.dice.rolls(4);
		Deeds.yearly(g.w);
		assertEquals(12 + 10 * 12, content.asleepUntil);
	}

	/** Provinces 3 and 10 are one step from the lair, 5 and 26 three. */
	@Test
	void aBoldPowerReachesAStepFurther() {
		Fixture f = new Fixture();
		f.kingdom(0, TOWN, 3, 5, 26);
		assertEquals(List.of(3, TOWN), ids(Deeds.targets(f.w, power(f, Power.Rank.GREAT))));
		assertEquals(List.of(3, TOWN, 5, 26), ids(Deeds.targets(f.w, power(f, Power.Rank.GREAT, Trait.BOLD))));
		assertEquals(List.of(3, TOWN), ids(Deeds.targets(f.w, power(f, Power.Rank.LESSER))));
	}

	private static List<Integer> ids(List<Province> provinces) {
		return provinces.stream().map(p -> p.id).toList();
	}

	/**
	 * In June a host of 3000 against a great power of full might 1800 (edge +2) and skill 3 on
	 * plains: the margin is d10 - d10 + mil - 1 at full might, and each side loses as an army does.
	 */
	@Test
	void aHuntIsABattleThatWearsThePowerDown() {
		int[][] rolls = {{4, 6}, {10, 1}, {10, 1}, {10, 1}};
		int[] before = {1800, 1800, 1400, 500}, after = {1620, 1080, 840, 300}, losses = {600, 150, 150, 150};
		for (int i = 0; i < rolls.length; i++) {
			Fixture f = new Fixture();
			f.w.month = Fixture.SUMMER;
			Realm r = town(f);
			r.manpower = 5000;
			Power p = power(f, Power.Rank.GREAT);
			p.might = before[i];
			f.dice.rolls(rolls[i]);
			Deeds.fight(f.w, p, r, r, null, 3000, 0);
			assertEquals(after[i], p.might);
			assertEquals(5000 - losses[i], r.manpower);
			assertEquals(i < 3, p.alive, "routed below a fifth of its full might, it dies");
			assertEquals(i == 2, p.alive && !p.awake(f.w.now()), "left under half, it sleeps");
			assertEquals(i < 3
					? new PowerEvents.Hunted(6, p.id, r.id, LAIR, 1, losses[i],
							i == 0 ? PowerEvents.Hunt.DRIVEN_OFF : PowerEvents.Hunt.ON)
					: new PowerEvents.Slain(6, p.id, r.id, LAIR, 1, 150), f.w.log.events().getFirst());
			assertEquals(i == 1 || i == 2, f.w.log.events().getFirst().minor(), "a hunt that goes on is minor");
		}
	}

	/**
	 * Hunters that routed it in March fight it again in April without a new hunt: a stand-off ends
	 * the hunt, its one line counting both months and all who fell.
	 */
	@Test
	void huntersWhoDroveItBackFightAgainNextMonth() {
		Fixture f = new Fixture();
		Realm r = town(f);
		r.manpower = 5000;
		Power p = power(f, Power.Rank.GREAT);
		Deeds.harm(f.w, p, f.province(TOWN));
		f.w.month = 2;
		f.dice.rolls(10, 1);
		Deeds.fight(f.w, p, r, r, null, 3000, 0);
		f.w.month = 3;
		f.dice.draws(0.99).rolls(5, 5);
		Deeds.monthly(f.w);
		assertEquals(new PowerEvents.Hunted(3, p.id, r.id, LAIR, 2, 450, PowerEvents.Hunt.DRIVEN_OFF), last(f));
	}

	@Test
	void aWrathfulPowerAnswersAHuntWithFire() {
		Fixture f = new Fixture();
		Realm r = town(f);
		r.manpower = 5000;
		Power p = power(f, Power.Rank.GREAT, Trait.WRATHFUL);
		f.dice.rolls(5, 5);
		Deeds.fight(f.w, p, r, r, null, 3000, 0);
		assertEquals(new PowerEvents.Raided(0, p.id, TOWN, r.id, 50, true), last(f));
	}

	/** Raided at month 0 and hunted then, the realm does not hunt again in year 2. */
	@Test
	void aRealmHuntsAPowerAtMostOnceInTenYears() {
		Fixture f = new Fixture();
		Realm r = town(f);
		r.manpower = 5000;
		Power p = power(f, Power.Rank.GREAT);
		Deeds.harm(f.w, p, f.province(TOWN));
		f.dice.rolls(5, 5);
		Deeds.fight(f.w, p, r, r, null, 3000, 0);
		int events = f.w.log.size();
		f.w.month = 14;
		f.dice.draws(0.99, 0);
		Deeds.monthly(f.w);
		assertEquals(events, f.w.log.size());
	}

	/** A harmed realm whose host would surely go: never in January, and in March it goes. */
	@Test
	void noHuntInWinter() {
		for (int month : new int[] {0, 2}) {
			Fixture f = new Fixture();
			Realm r = town(f);
			r.manpower = 5000;
			Deeds.harm(f.w, power(f, Power.Rank.GREAT), f.province(TOWN));
			f.w.month = month;
			f.dice.draws(0.99, 0);
			Deeds.monthly(f.w);
			assertEquals(month == 2, last(f) instanceof PowerEvents.Hunted);
		}
	}

	/**
	 * 1000 against 500 left of its might is an edge of +3: routed below a fifth, it dies. The
	 * bounty, 100, has stood two years. The lair is left a vault holding the hoard.
	 */
	@Test
	void aCompanyThatSlaysItIsPaidTheBountyGrownATenthAYear() {
		Fixture f = new Fixture();
		Realm r = town(f);
		Power p = power(f, Power.Rank.GREAT);
		Deeds.harm(f.w, p, f.province(TOWN));
		f.w.month = 24;
		Realm company = f.w.newRealm(RealmKind.COMPANY, 0);
		p.might = 500;
		f.dice.rolls(10, 1);
		Deeds.fight(f.w, p, company, r, f.army(company, 1000, LAIR), 1000, 0);
		assertFalse(p.alive);
		assertEquals(120, company.treasury);
		assertEquals(950 - 120, r.treasury);
		Site lair = f.province(LAIR).sites.getFirst();
		assertEquals(List.of(SiteKind.VAULT, 4, 50), List.of(lair.kind(), lair.tier(), lair.wealth()));
		assertInstanceOf(PowerEvents.Slain.class, f.w.log.events().get(lair.causeEvent()));
	}

	@Test
	void theAgeIsACountOfTheGreatPowersLiving() {
		int[][] cases = {{6, 4}, {6, 3}, {6, 2}, {6, 1}, {10, 3}, {10, 2}};
		Age[] ages = {Age.MYTH, Age.LEGENDS, Age.LEGENDS, Age.ONE, Age.THREE, Age.TWO};
		for (int i = 0; i < cases.length; i++) {
			Fixture f = new Fixture();
			for (int k = 0; k < cases[i][0]; k++) {
				power(f, Power.Rank.GREAT).alive = k < cases[i][1];
			}
			assertEquals(ages[i], Age.of(f.w));
		}
		Fixture f = new Fixture();
		power(f, Power.Rank.GREAT).alive = false;
		Power lesser = power(f, Power.Rank.LESSER);
		assertEquals(Age.HEROES, Age.of(f.w));
		lesser.alive = false;
		assertEquals(Age.CROWNS, Age.of(f.w));
	}

	@Test
	void theAgeNeverTurnsBackAndTheWorldMakesTheSamePowers() {
		for (long seed = 1; seed <= 5; seed++) {
			World w = Simulation.run(seed, 200, World.NONE);
			Age now = Age.MYTH;
			for (Event e : w.log.events()) {
				if (e instanceof PowerEvents.AgeTurned x) {
					assertEquals(now, x.from());
					assertTrue(x.to().compareTo(now) > 0);
					now = x.to();
				}
			}
			assertEquals(Age.of(w), now);
			assertEquals(made(WorldGen.generate(seed, World.NONE)), made(WorldGen.generate(seed, World.NONE)));
		}
	}

	private static List<String> made(World w) {
		List<String> out = new ArrayList<>();
		w.powers.forEach(p -> out.add(p.rank + p.creature + p.name + p.lair + p.temper + p.asleepUntil));
		return out;
	}
}
