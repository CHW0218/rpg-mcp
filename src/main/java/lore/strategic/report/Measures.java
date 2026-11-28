package lore.strategic.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Grid;
import lore.strategic.model.Province;
import lore.strategic.model.Stats;
import lore.strategic.model.World;

/** The measurements of spec 13: sampling during a run and the per-run results. */
public final class Measures {
	private Measures() {
	}

	/** Tick step 10: counts realm-months, and at each year's end takes the yearly samples. */
	public static void sample(World w) {
		Stats s = w.stats;
		int landed = w.landed().size();
		s.landedRealmMonths += landed;
		if (w.monthOfYear() != WorldTuning.MONTHS_PER_YEAR) {
			return;
		}
		s.livingMin = Math.min(s.livingMin, landed);
		s.livingMax = Math.max(s.livingMax, landed);
		int devastated = 0;
		for (Province p : w.provinces) {
			if (p.devastation >= WorldTuning.DEVASTATION_HIGH) {
				devastated++;
			}
		}
		s.devastatedShareSum += (double) devastated / Grid.SIZE;
		s.yearlySamples++;
		s.years.add(Series.sample(w));
		if (w.year() % WorldTuning.TURNOVER_YEARS == 0) {
			s.recordOwners(w.year(), w.provinces);
		}
	}

	/** The run's measurements, in the order of the spec's table. Shares are in percent. */
	public static List<Measurement> of(World w) {
		Stats s = w.stats;
		double years = (double) (w.month + 1) / WorldTuning.MONTHS_PER_YEAR;
		List<Measurement> out = new ArrayList<>();
		out.add(measure("wars started per decade", s.warsStarted * WorldTuning.DECADE_YEARS / years,
				WorldTuning.TARGET_WARS_PER_DECADE));
		for (Map.Entry<Integer, int[]> e : s.owners.entrySet()) {
			int[] before = s.owners.get(e.getKey() - WorldTuning.TURNOVER_YEARS);
			if (before != null) {
				String name = "owner changed, year " + (e.getKey() - WorldTuning.TURNOVER_YEARS) + " to " + e.getKey()
						+ " (%)";
				out.add(percent(name, changed(before, e.getValue()), WorldTuning.TARGET_TURNOVER));
			}
		}
		out.add(measure("realms destroyed per century", s.landedDestroyed * WorldTuning.CENTURY_YEARS / years,
				WorldTuning.TARGET_DESTROYED_PER_CENTURY));
		out.add(measure("realms founded per century", s.landedFounded * WorldTuning.CENTURY_YEARS / years,
				WorldTuning.TARGET_FOUNDED_PER_CENTURY));
		out.add(measure("living realms, lowest yearly sample", s.livingMin, WorldTuning.TARGET_LIVING_REALMS));
		out.add(measure("living realms, highest yearly sample", s.livingMax, WorldTuning.TARGET_LIVING_REALMS));
		out.add(percent("largest realm's share of owned provinces (%)", largestShare(w),
				WorldTuning.TARGET_LARGEST_SHARE));
		out.add(percent("provinces with devastation >= 50, yearly mean (%)",
				s.yearlySamples == 0 ? 0 : s.devastatedShareSum / s.yearlySamples,
				WorldTuning.TARGET_DEVASTATED_SHARE));
		double realmCenturies = (double) s.landedRealmMonths
				/ (WorldTuning.CENTURY_YEARS * WorldTuning.MONTHS_PER_YEAR);
		out.add(measure("rulers per realm per century", realmCenturies == 0 ? 0 : s.rulers / realmCenturies,
				WorldTuning.TARGET_RULERS_PER_CENTURY));
		int sites = 0;
		int unowned = 0;
		for (Province p : w.provinces) {
			sites += p.sites.size();
			unowned += p.owner == World.NONE ? 1 : 0;
		}
		out.add(measure("sites per province", (double) sites / Grid.SIZE, WorldTuning.TARGET_SITES_PER_PROVINCE));
		out.add(percent("unowned provinces (%)", (double) unowned / Grid.SIZE, WorldTuning.TARGET_UNOWNED_SHARE));
		out.add(measure("risings per century", s.risings * WorldTuning.CENTURY_YEARS / years,
				WorldTuning.TARGET_RISINGS_PER_CENTURY));
		out.add(measure("bankruptcies per century", s.bankruptcies * WorldTuning.CENTURY_YEARS / years,
				WorldTuning.TARGET_BANKRUPTCIES_PER_CENTURY));
		return out;
	}

	private static Measurement measure(String name, double value, double[] target) {
		return new Measurement(name, value, target[0], target[1]);
	}

	private static Measurement percent(String name, double share, double[] target) {
		return new Measurement(name, share * WorldTuning.PERCENT, target[0] * WorldTuning.PERCENT,
				target[1] * WorldTuning.PERCENT);
	}

	private static double changed(int[] before, int[] after) {
		int changed = 0;
		for (int i = 0; i < before.length; i++) {
			changed += before[i] != after[i] ? 1 : 0;
		}
		return (double) changed / before.length;
	}

	/** The largest realm's share of all owned provinces; zero if none is owned. */
	static double largestShare(World w) {
		int[] count = new int[w.realms.size()];
		int owned = 0;
		int largest = 0;
		for (Province p : w.provinces) {
			if (p.owner != World.NONE) {
				owned++;
				largest = Math.max(largest, ++count[p.owner]);
			}
		}
		return owned == 0 ? 0 : (double) largest / owned;
	}
}
