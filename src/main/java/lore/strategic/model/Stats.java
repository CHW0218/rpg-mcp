package lore.strategic.model;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Raw counters gathered during a run for the measurements (spec 13). */
public final class Stats {
	public int warsStarted;
	public int risings;
	public int bankruptcies;
	/** KINGDOMs and CITYs destroyed, and founded after world generation. */
	public int landedDestroyed;
	public int landedFounded;
	/** Rulers of KINGDOMs and CITYs who took a throne, the first rulers included. */
	public int rulers;
	/** Months lived by KINGDOMs and CITYs, summed over realms. */
	public long landedRealmMonths;
	/** Province owners by year: year 0 is the generated world, year N the end of year N. */
	public final TreeMap<Integer, int[]> owners = new TreeMap<>();
	/** Fewest and most living KINGDOMs and CITYs over the yearly samples. */
	public int livingMin = Integer.MAX_VALUE;
	public int livingMax = Integer.MIN_VALUE;
	/** Sum over yearly samples of the share of provinces with devastation at or above 50. */
	public double devastatedShareSum;
	public int yearlySamples;
	/** One sample per year, in order. */
	public final List<YearSample> years = new ArrayList<>();

	public void recordOwners(int year, Province[] provinces) {
		int[] snapshot = new int[provinces.length];
		for (Province p : provinces) {
			snapshot[p.id] = p.owner;
		}
		owners.put(year, snapshot);
	}
}
