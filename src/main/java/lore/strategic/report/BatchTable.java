package lore.strategic.report;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import lore.strategic.kernel.WorldTuning;

/**
 * The batch table of spec 13: each measure's median, minimum, maximum and share of seeds inside its
 * target.
 */
public final class BatchTable {
	private BatchTable() {
	}

	/**
	 * One row per measure over runs that all report the same measures. A measure passes when every
	 * seed is inside the target range.
	 */
	public static List<String> lines(List<List<Measurement>> runs) {
		List<String> out = new ArrayList<>();
		out.add(String.format(Locale.ROOT, "%-52s %-15s %8s %8s %8s %9s  %s", "measure (" + runs.size() + " seeds)",
				"target", "median", "min", "max", "in range", "result"));
		if (runs.isEmpty()) {
			return out;
		}
		for (int row = 0; row < runs.get(0).size(); row++) {
			Measurement first = runs.get(0).get(row);
			double[] values = new double[runs.size()];
			int passing = 0;
			for (int run = 0; run < runs.size(); run++) {
				Measurement m = runs.get(run).get(row);
				values[run] = m.value();
				passing += m.pass() ? 1 : 0;
			}
			Arrays.sort(values);
			double inRange = WorldTuning.PERCENT * passing / runs.size();
			out.add(String.format(Locale.ROOT, "%-52s %-15s %8.2f %8.2f %8.2f %8.0f%%  %s", first.name(),
					first.target(), median(values), values[0], values[values.length - 1], inRange,
					Measurement.verdict(passing == runs.size())));
		}
		return out;
	}

	private static double median(double[] sorted) {
		int middle = sorted.length / WorldTuning.HALF;
		boolean even = sorted.length % WorldTuning.HALF == 0;
		return even ? (sorted[middle - 1] + sorted[middle]) / WorldTuning.HALF : sorted[middle];
	}
}
