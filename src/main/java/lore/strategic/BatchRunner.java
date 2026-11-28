package lore.strategic;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Stats;
import lore.strategic.model.World;
import lore.strategic.report.BatchTable;
import lore.strategic.report.Measurement;
import lore.strategic.report.Measures;
import lore.strategic.report.Series;

/**
 * Runs a range of seeds and prints the measurements table and each seed's log hash (spec 14).
 *
 * <pre>
 * BatchRunner --seeds A..B --years Y [--crisis YEAR] [--series]
 * </pre>
 */
public final class BatchRunner {
	private BatchRunner() {
	}

	public static void main(String[] argv) {
		Args args = Args.parse(argv);
		List<List<Measurement>> runs = new ArrayList<>();
		List<String> hashes = new ArrayList<>();
		List<Stats> stats = new ArrayList<>();
		for (long seed = args.firstSeed(); seed <= args.lastSeed(); seed++) {
			World w = Simulation.run(seed, args.years(), args.crisisYear());
			runs.add(Measures.of(w));
			stats.add(w.stats);
			hashes.add("seed " + seed + "  " + w.log.hash());
		}
		BatchTable.lines(runs).forEach(System.out::println);
		System.out.println();
		if (args.series()) {
			Series.lines(stats).forEach(System.out::println);
			System.out.println();
		}
		hashes.forEach(System.out::println);
	}
}
