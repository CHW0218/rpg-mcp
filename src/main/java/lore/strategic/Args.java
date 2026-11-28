package lore.strategic;

import java.nio.file.Path;
import lore.strategic.model.World;

/** Command-line options shared by the two programs (spec 14). */
record Args(long firstSeed, long lastSeed, int years, int crisisYear, boolean verbose, boolean series, Path out) {

	static Args parse(String[] argv) {
		long first = 1;
		long last = 1;
		int years = 0;
		int crisis = World.NONE;
		boolean verbose = false;
		boolean series = false;
		Path out = null;
		for (int i = 0; i < argv.length; i++) {
			switch (argv[i]) {
			case "--seed" -> {
				first = Long.parseLong(value(argv, ++i));
				last = first;
			}
			case "--seeds" -> {
				String[] range = value(argv, ++i).split("\\.\\.");
				first = Long.parseLong(range[0]);
				last = Long.parseLong(range[range.length - 1]);
			}
			case "--years" -> years = Integer.parseInt(value(argv, ++i));
			case "--crisis" -> crisis = Integer.parseInt(value(argv, ++i));
			case "--out" -> out = Path.of(value(argv, ++i));
			case "--verbose" -> verbose = true;
			case "--series" -> series = true;
			default -> throw new IllegalArgumentException("Unknown option: " + argv[i]);
			}
		}
		if (years <= 0 || last < first) {
			throw new IllegalArgumentException("--years must be positive and the seed range ascending");
		}
		return new Args(first, last, years, crisis, verbose, series, out);
	}

	private static String value(String[] argv, int i) {
		if (i >= argv.length) {
			throw new IllegalArgumentException("Missing value for " + argv[i - 1]);
		}
		return argv[i];
	}
}
