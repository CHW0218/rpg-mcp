package lore.strategic.model;

import lore.strategic.kernel.WorldTuning;

/** The 8 by 6 grid: ids, neighbours and step distances (spec 3). */
public final class Grid {
	public static final int WIDTH = WorldTuning.GRID_WIDTH;
	public static final int HEIGHT = WorldTuning.GRID_HEIGHT;
	public static final int SIZE = WIDTH * HEIGHT;

	private Grid() {
	}

	public static int id(int x, int y) {
		return y * WIDTH + x;
	}

	/** Orthogonal neighbours, sorted ascending. */
	public static int[] neighbors(int id) {
		int x = id % WIDTH;
		int y = id / WIDTH;
		int[] tmp = new int[4];
		int n = 0;
		if (y > 0) {
			tmp[n++] = id(x, y - 1);
		}
		if (x > 0) {
			tmp[n++] = id(x - 1, y);
		}
		if (x < WIDTH - 1) {
			tmp[n++] = id(x + 1, y);
		}
		if (y < HEIGHT - 1) {
			tmp[n++] = id(x, y + 1);
		}
		int[] out = new int[n];
		System.arraycopy(tmp, 0, out, 0, n);
		return out;
	}

	/**
	 * Breadth-first step distance. Armies may cross any province, so on the full grid this equals
	 * the Manhattan distance.
	 */
	public static int distance(int a, int b) {
		return Math.abs(a % WIDTH - b % WIDTH) + Math.abs(a / WIDTH - b / WIDTH);
	}

	/**
	 * The first step from {@code from} toward {@code to}: the lowest-id neighbour one step closer.
	 */
	public static int nextStep(int from, int to) {
		int d = distance(from, to);
		for (int n : neighbors(from)) {
			if (distance(n, to) < d) {
				return n;
			}
		}
		return from;
	}
}
