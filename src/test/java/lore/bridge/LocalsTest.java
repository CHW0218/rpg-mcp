package lore.bridge;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lore.strategic.Simulation;
import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import org.junit.jupiter.api.Test;

/**
 * A local person is the same person for their whole term (code design sight, section 5; nature).
 */
class LocalsTest {
	private static final int SEEDS = 10, MONTHS = 60;

	/**
	 * Every local, seen each month of five years of play, keeps one name, byname, temper, what sets
	 * them apart, past and mark for their term: across a change of their realm's ruler and while
	 * others' terms end and begin. A town whose people changed has its locals drawn of the new
	 * people, so the key holds the people too.
	 */
	@Test
	void aLocalIsOnePersonForTheirTerm() {
		int across = 0, replaced = 0;
		Set<String> peopleChanged = new TreeSet<>();
		for (long seed = 1; seed <= SEEDS; seed++) {
			World w = WorldGen.generate(seed, World.NONE);
			Schedule schedule = Simulation.schedule();
			Map<String, String> self = new TreeMap<>(), people = new TreeMap<>();
			Map<String, Integer> ruler = new TreeMap<>();
			int history = WorldStore.HISTORY_YEARS * WorldTuning.MONTHS_PER_YEAR;
			for (int m = 0; m < history + MONTHS; m++) {
				schedule.month(w);
				for (Province p : m < history - 1 ? List.<Province> of() : List.of(w.provinces)) {
					if (p.wild()) {
						continue;
					}
					List<Locals.Local> set = Locals.set(w, p);
					List<Nature> natures = Nature.of(w, p, set);
					for (int i = 0; i < set.size(); i++) {
						Locals.Local l = set.get(i);
						String key = seed + ":" + l.worldRef() + ":" + p.majority();
						String was = people.put(seed + ":" + l.worldRef(), "" + p.majority());
						if (was != null && !was.equals("" + p.majority())) {
							peopleChanged.add(seed + ":" + p.id + ":" + w.month);
						}
						replaced += self.containsKey(key) || m == history - 1
								|| l.role().ordinal() >= Locals.Role.HEAD.ordinal() ? 0 : 1;
						assertEquals(self.computeIfAbsent(key, k -> said(w, l, natures.get(set.indexOf(l)))),
								said(w, l, natures.get(set.indexOf(l))), key);
						int now = w.realm(p.owner) == null ? World.NONE : w.realm(p.owner).ruler;
						across += ruler.computeIfAbsent(key, k -> now) != now ? 1 : 0;
					}
				}
			}
		}
		assertTrue(across > 0 && replaced > 0, across + " terms across a new ruler, " + replaced + " officers new");
		System.out.println("Towns whose people changed in " + MONTHS + " months on " + SEEDS + " seeds: "
				+ peopleChanged.size() + " " + peopleChanged);
	}

	private static String said(World w, Locals.Local l, Nature n) {
		return String.join(" | ", l.name(), l.byname(w), l.temper().toString(), String.valueOf(l.apart()),
				String.valueOf(l.past()),
				String.valueOf(n.mark()).replaceAll(" \\((?:\\d+ \\w+|this month)( ago)?\\)", ""));
	}
}
