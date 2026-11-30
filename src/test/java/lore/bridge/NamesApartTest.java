package lore.bridge;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.ground.Ground;
import lore.strategic.Simulation;
import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.Person;
import lore.strategic.model.Power;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.troubles.Troubles;
import org.junit.jupiter.api.Test;

/**
 * Code design polish, section 5: on ten seeds, no two names a band can meet in one province (its
 * people of every kind, and the places within a day's road) share their first three letters in more
 * than one province in fifty.
 */
class NamesApartTest {
	private static final int SEEDS = 10, MOST_IN_FIFTY = 1;

	@Test
	void namesABandCanMeetInOneProvinceAreApart() {
		int provinces = 0;
		List<String> alike = new ArrayList<>();
		for (long seed = 1; seed <= SEEDS; seed++) {
			World w = WorldGen.generate(seed, World.NONE);
			Schedule schedule = Simulation.schedule();
			for (int m = 0; m < WorldStore.HISTORY_YEARS * WorldTuning.MONTHS_PER_YEAR; m++) {
				schedule.month(w);
			}
			int[][] days = Ground.days(w);
			List<Locals.Local> locals = Locals.all(w);
			for (Province p : w.provinces) {
				if (p.wild()) {
					continue;
				}
				provinces++;
				Map<String, String> names = met(w, p, days, locals);
				List<String> keys = new ArrayList<>(names.keySet());
				for (int i = 0; i < keys.size(); i++) {
					for (int j = i + 1; j < keys.size(); j++) {
						String a = names.get(keys.get(i)), b = names.get(keys.get(j));
						if (a.regionMatches(true, 0, b, 0, 3)) {
							alike.add(seed + ":" + p.name + ": " + a + " (" + keys.get(i) + "), " + b + " ("
									+ keys.get(j) + ")");
							i = j = keys.size();
						}
					}
				}
			}
		}
		System.out.println("Provinces with two names alike: " + alike.size() + " of " + provinces + " " + alike);
		assertTrue(alike.size() * 50 <= provinces * MOST_IN_FIFTY, alike.size() + " of " + provinces + ": " + alike);
	}

	/** Whom and what a band can meet in the province, by who or what it is. */
	private static Map<String, String> met(World w, Province p, int[][] days, List<Locals.Local> locals) {
		Map<String, String> out = new LinkedHashMap<>();
		out.put("town", p.name);
		for (Province q : w.provinces) {
			if (q != p && days[p.id][q.id] <= 1) {
				out.put("road to p" + q.id, q.name);
			}
		}
		locals.stream().filter(l -> l.province() == p.id).forEach(l -> out.put(l.worldRef(), l.name()));
		for (Person x : w.persons) {
			if (x.alive && People.where(w, x) == p.id) {
				out.put("person:" + x.id, x.name);
			}
		}
		for (Power x : w.powers) {
			if (x.lair == p.id) {
				out.put("power:" + x.id, x.name);
			}
		}
		Troubles.of(p).forEach(t -> {
			Dens.Den d = Dens.of(w, p, t);
			if (d.leader() != null) {
				out.put("den leader " + t.kind(), d.leader());
			}
		});
		return out;
	}
}
