package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.Cause;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import lore.strategic.report.Titles;
import org.junit.jupiter.api.Test;

/**
 * Code design sight, sections 2 and 5: wars, battles and towns taken have names; names are told
 * apart.
 */
class NamesTest {
	@Test
	void warsBattlesAndTownsTakenAreNamedAndTheSecondOfANameIsTheSecond() {
		Fixture f = new Fixture();
		f.kingdom(0, 0);
		f.kingdom(0, 1);
		f.person(0, 30).name = "Aldric";
		List<Event> events = List.of(new Event.WarDeclared(0, 0, 1, Cause.CLAIM, 5, 0),
				new Event.WarDeclared(1, 0, 1, Cause.CLAIM, 5, 0),
				new Event.WarDeclared(2, 0, 1, Cause.SUBJUGATE, 5, 0),
				new Event.PretenderRose(3, 2, 1, 1, 1, true, false),
				new Event.Battle(4, 5, Event.Outcome.ROUT, 0, 1, 1200, false),
				new Event.Battle(10, 5, Event.Outcome.WIN, 1, 0, 1200, false),
				new Event.Battle(40, 5, Event.Outcome.WIN, 0, 1, 3000, false),
				new Event.Battle(41, 5, Event.Outcome.WIN, 0, 1, 1100, false),
				new Event.Battle(80, 5, Event.Outcome.WIN, 0, 1, 500, true), new Event.LeaderKilled(80, 2, 1, 5),
				new Event.Battle(120, 5, Event.Outcome.ROUT, 0, 1, 900, false),
				new Event.Battle(121, 5, Event.Outcome.ROUT, 0, 1, 1500, false),
				new Event.Battle(200, 5, Event.Outcome.WIN, 0, 1, 1200, false),
				new Event.Battle(210, 5, Event.Outcome.WIN, 2, 0, 1200, false),
				new Event.SiegeWon(300, 5, 0, 3, true, false), new Event.SiegeWon(301, 5, 1, 1, false, true),
				new Event.SiegeWon(302, 5, 0, 1, false, true), new Event.SiegeWon(303, 5, 3, 1, false, true),
				new Event.SiegeWon(304, 5, 0, 1, false, false));
		events.forEach(f.w::log);
		List<String> names = events.stream().map(e -> Titles.of(f.w, e)).toList();
		assertEquals(List.of("the War of P5", "the Second War of P5", "the War of Kingdom 0 and Kingdom 1",
				"Aldric's Rising", "the Rout at P5", "the Battle of P5", "the Slaughter at P5", "the Battles of P5",
				"Aldric's Fall", "", "", "the Second Rout at P5", "the Second Battle of P5", "the Third Battle of P5",
				"the Sack of P5", "the Fall of P5", "the Struggle for P5", "the Second Fall of P5", ""), names);
		assertEquals("The Battle of P5: Kingdom 1 beat Kingdom 0 at P5. 1200 fell.",
				ChronicleText.of(f.w, events.get(5)));
	}

	@Test
	void aNameStaysAsTheLogGrowsAndBelongsToOneGroup() {
		World w = WorldGen.generate(1, World.NONE);
		Schedule schedule = Simulation.schedule();
		for (int month = 0; month < 100 * 12; month++) {
			schedule.month(w);
		}
		List<String> early = w.log.events().stream().map(e -> Titles.of(w, e)).toList();
		for (int month = 0; month < 100 * 12; month++) {
			schedule.month(w);
		}
		List<String> late = w.log.events().stream().map(e -> Titles.of(w, e)).toList();
		assertEquals(early, late.subList(0, early.size()));
		Map<String, Integer> last = new HashMap<>();
		for (int i = 0; i < late.size(); i++) {
			Integer before = late.get(i).isEmpty() ? null : last.put(late.get(i), w.log.events().get(i).month());
			assertTrue(before == null || w.log.events().get(i).month() - before <= 36, late.get(i));
		}
	}

	@Test
	void noTwoProvincesOfARealmShareTheirFirstThreeLettersOnTwentySeeds() {
		List<String> alike = new ArrayList<>();
		for (long seed = 1; seed <= 20; seed++) {
			World w = WorldGen.generate(seed, World.NONE);
			for (Province a : w.provinces) {
				for (Province b : w.provinces) {
					if (a.id < b.id && a.owner != World.NONE && a.owner == b.owner
							&& a.name.regionMatches(true, 0, b.name, 0, 3)) {
						alike.add(seed + ": " + a.name + ", " + b.name);
					}
				}
			}
			for (Realm r : w.landed()) {
				for (int k : r.kin) {
					if (w.person(k).name.regionMatches(true, 0, w.person(r.ruler).name, 0, 3)) {
						alike.add(seed + ": " + w.person(k).name + " of the house of " + w.person(r.ruler).name);
					}
				}
			}
		}
		assertEquals(List.of(), alike);
	}
}
