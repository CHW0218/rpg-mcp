package lore.strategic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.World;
import lore.strategic.report.Chronicle;
import lore.strategic.report.Measurement;
import lore.strategic.report.Measures;
import lore.strategic.report.WorldReport;

/**
 * Runs one seed and writes its chronicle, measurements and final world (spec 14).
 *
 * <pre>
 * HistoryRunner --seed N --years Y [--crisis YEAR] [--verbose] --out DIR
 * </pre>
 */
public final class HistoryRunner {
	private HistoryRunner() {
	}

	public static void main(String[] argv) throws IOException {
		Args args = Args.parse(argv);
		if (args.out() == null) {
			throw new IllegalArgumentException("--out DIR is required");
		}
		long seed = args.firstSeed();
		World w = Simulation.run(seed, args.years(), args.crisisYear());
		Files.createDirectories(args.out());
		write(args.out(), "chronicle-" + seed + ".txt", Chronicle.lines(w, args.verbose()));
		write(args.out(), "measures-" + seed + ".txt", measures(w));
		write(args.out(), "world-" + seed + ".txt", WorldReport.lines(w));
	}

	private static List<String> measures(World w) {
		List<String> lines = new ArrayList<>();
		for (Measurement m : Measures.of(w)) {
			lines.add(m.line());
		}
		lines.add("log sha-256: " + w.log.hash());
		return lines;
	}

	private static void write(Path dir, String name, List<String> lines) throws IOException {
		Path file = dir.resolve(name);
		Files.write(file, lines);
		System.out.println("wrote " + file);
	}
}
