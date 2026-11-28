package lore.strategic.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Army;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Stats;
import lore.strategic.model.World;
import lore.strategic.model.YearSample;

/** The per-decade series that shows how the loops settle (spec 17.14). */
public final class Series {
	private Series() {
	}

	/** The state of the world at the end of a year. */
	static YearSample sample(World w) {
		double devastation = 0;
		double unrest = 0;
		for (Province p : w.provinces) {
			devastation += p.devastation;
			unrest += p.unrest;
		}
		List<Realm> landed = w.landed();
		double stability = 0;
		long treasury = 0;
		long income = 0;
		long maxManpower = 0;
		long armies = 0;
		for (Realm r : landed) {
			stability += r.stability;
			treasury += r.treasury;
			income += r.income;
			maxManpower += r.maxManpower;
		}
		for (Army a : w.armies) {
			armies += w.realm(a.realm).kind.landed() ? a.size : 0;
		}
		return new YearSample(devastation / Grid.SIZE, unrest / Grid.SIZE,
				landed.isEmpty() ? 0 : stability / landed.size(), landed.size(), Measures.largestShare(w),
				w.wars.size(), w.stats.risings, treasury, income, armies, maxManpower);
	}

	/**
	 * One row per decade, each value averaged over the decade's yearly samples and over the seeds:
	 * devastation and unrest are means over all provinces, stability a mean over living KINGDOMs
	 * and CITYs; risings are counted per decade; the last two columns are totals divided by totals.
	 */
	public static List<String> lines(List<Stats> runs) {
		List<String> out = new ArrayList<>();
		out.add(String.format(Locale.ROOT, "%-9s %7s %7s %7s %7s %8s %6s %8s %9s %9s", "years", "devast", "unrest",
				"stabil", "realms", "largest%", "wars", "risings", "treas/inc", "army/max"));
		int years = runs.isEmpty() ? 0 : runs.get(0).years.size();
		for (int from = 0; from + WorldTuning.DECADE_YEARS <= years; from += WorldTuning.DECADE_YEARS) {
			out.add(decade(runs, from));
		}
		return out;
	}

	private static String decade(List<Stats> runs, int from) {
		double devastation = 0;
		double unrest = 0;
		double stability = 0;
		double realms = 0;
		double largest = 0;
		double wars = 0;
		double risings = 0;
		double treasury = 0;
		double income = 0;
		double armies = 0;
		double maxManpower = 0;
		for (Stats run : runs) {
			for (int year = from; year < from + WorldTuning.DECADE_YEARS; year++) {
				YearSample y = run.years.get(year);
				devastation += y.meanDevastation();
				unrest += y.meanUnrest();
				stability += y.meanStability();
				realms += y.livingRealms();
				largest += y.largestShare();
				wars += y.wars();
				treasury += y.treasury();
				income += y.income();
				armies += y.armies();
				maxManpower += y.maxManpower();
			}
			int before = from == 0 ? 0 : run.years.get(from - 1).risingsSoFar();
			risings += run.years.get(from + WorldTuning.DECADE_YEARS - 1).risingsSoFar() - before;
		}
		double samples = (double) runs.size() * WorldTuning.DECADE_YEARS;
		return String.format(Locale.ROOT, "%-9s %7.1f %7.1f %7.2f %7.1f %8.1f %6.2f %8.1f %9.1f %9.2f",
				(from + 1) + "-" + (from + WorldTuning.DECADE_YEARS), devastation / samples, unrest / samples,
				stability / samples, realms / samples, WorldTuning.PERCENT * largest / samples, wars / samples,
				risings / runs.size(), income == 0 ? 0 : treasury / income,
				maxManpower == 0 ? 0 : armies / maxManpower);
	}
}
