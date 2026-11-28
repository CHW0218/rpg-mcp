package lore.strategic.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import lore.strategic.Simulation;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Step (a) changes no behaviour: the log hashes of seeds 1 to 20 equal those stored before it. */
@Timeout(value = 300, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class HashTest {
	private static final int YEARS = 200;
	private static final int CRISIS_YEAR = 120;
	private static final int LAST_SEED = 20;

	@Test
	void plainRunsKeepTheirHashes() throws IOException {
		assertEquals(stored("hashes-before-step-a.txt"), hashes(World.NONE));
	}

	@Test
	void crisisRunsKeepTheirHashes() throws IOException {
		assertEquals(stored("hashes-before-step-a-crisis120.txt"), hashes(CRISIS_YEAR));
	}

	/** The "seed N hash" lines of a stored batch output. */
	private static List<String> stored(String file) throws IOException {
		List<String> out = new ArrayList<>();
		try (InputStream in = HashTest.class.getResourceAsStream("/lore/" + file)) {
			for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
				if (line.startsWith("seed ")) {
					out.add(line);
				}
			}
		}
		return out;
	}

	private static List<String> hashes(int crisisYear) {
		List<String> out = new ArrayList<>();
		for (long seed = 1; seed <= LAST_SEED; seed++) {
			out.add("seed " + seed + "  " + Simulation.run(seed, YEARS, crisisYear).log.hash());
		}
		return out;
	}
}
