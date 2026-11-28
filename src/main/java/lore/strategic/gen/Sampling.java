package lore.strategic.gen;

import java.util.List;
import lore.strategic.model.Grid;

/** Farthest-point sampling (spec 3 steps 5 and 8). */
final class Sampling {
	private Sampling() {
	}

	/**
	 * Picks up to {@code count} of the candidates, starting from {@code first}: each next one
	 * maximises its minimum distance to those chosen so far (ties: lowest id). Candidates must be
	 * in ascending id.
	 */
	static int[] farthestPoints(List<Integer> candidates, int count, int first) {
		int[] chosen = new int[Math.min(count, candidates.size())];
		if (chosen.length == 0) {
			return chosen;
		}
		chosen[0] = first;
		for (int i = 1; i < chosen.length; i++) {
			int best = first;
			int bestDistance = -1;
			for (int c : candidates) {
				int nearest = Integer.MAX_VALUE;
				for (int j = 0; j < i; j++) {
					nearest = Math.min(nearest, Grid.distance(c, chosen[j]));
				}
				if (nearest > bestDistance) {
					bestDistance = nearest;
					best = c;
				}
			}
			chosen[i] = best;
		}
		return chosen;
	}
}
