package lore.strategic;

import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Module;
import lore.strategic.kernel.Modules;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.Realms;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.Schedule;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.World;
import lore.strategic.report.Measures;

/** Generates a world and runs it. */
public final class Simulation {
	private Simulation() {
	}

	/**
	 * Runs a seed for a number of years. {@code crisisYear} is the Great Incursion's year, or
	 * World.NONE.
	 */
	public static World run(long seed, int years, int crisisYear) {
		World w = WorldGen.generate(seed, crisisYear);
		w.schedule = schedule();
		for (int month = 0; month < years * WorldTuning.MONTHS_PER_YEAR; month++) {
			w.schedule.month(w);
		}
		return w;
	}

	/** The standard schedule. */
	public static Schedule schedule() {
		Registry r = new Registry();
		// Realm deaths and crowning run first in CLEANUP, before site expiry and lairs (spec 4 step 10).
		r.monthly(Phase.CLEANUP, Realms::deaths);
		r.monthly(Phase.CLEANUP, Realms::crownCities);
		for (Module m : Modules.standard()) {
			m.install(r);
		}
		r.monthly(Phase.CLEANUP, Measures::sample);
		return new Schedule(r);
	}
}
