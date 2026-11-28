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
	/** Stage 1 spec b.11: rulers' deaths, pretenders, coups, and how civil wars ended. */
	public int rulerDeaths, pretenders, coups, usurpations, pretendersFell, partitions;
	/** Design D section 4: exiles who rose or tried a coup. */
	public int exilesReturned;
	/**
	 * Stage 1 spec c.5: yearly samples of KINGDOMs and CITYs by step; edge losses, fallings-apart.
	 */
	public final long[] stepYears = new long[WorldTuning.STEP_MAX + 1];
	public int edgeLosses, fallingsApart;
	/**
	 * By Law: months of crown realms, of those in civil war; ended reigns, their months,
	 * depositions.
	 */
	public final long[] lawMonths = new long[Law.values().length], civilWarMonths = new long[Law.values().length];
	public final int[] reigns = new int[Law.values().length], deposed = new int[Law.values().length];
	public final long[] reignMonths = new long[Law.values().length];
	/** The rolls of b.6 made and fired: at a ruler's death, and while uneasy. */
	public final int[] rolls = new int[2], fired = new int[2];
	/** Over the yearly samples: the sum of the mean KINGDOM and CITY size, and the largest. */
	public double meanRealmSizeSum;
	public int largestRealmSize;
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
	/**
	 * Design stage 9, 5.3, by Trait: realm-months under a ruler who has it, wars declared and
	 * alliances made under one; and by people, the rulers seated and how many had each trait.
	 */
	public final long[] temperMonths = new long[Trait.values().length];
	public final int[] warsUnder = new int[Trait.values().length], alliancesUnder = new int[Trait.values().length];
	public final int[] rulersOf = new int[WorldTuning.PEOPLES];
	public final int[][] rulerTraits = new int[WorldTuning.PEOPLES][Trait.values().length];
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
