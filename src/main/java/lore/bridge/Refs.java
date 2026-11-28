package lore.bridge;

import java.util.Comparator;
import java.util.List;
import se.hirt.mcp.rpg.protocol.ErrorCode;
import se.hirt.mcp.rpg.protocol.RpgException;

/**
 * A reference that is missing or matches nothing is refused with what it takes and the nearest
 * names (code design stage 7, A1.1).
 */
final class Refs {
	static final int NEAREST = 3;

	private Refs() {
	}

	/**
	 * Not found: {@code param} takes {@code takes}; of {@code names}, those holding what was asked
	 * come first, then those beginning most alike, else their own order.
	 */
	static RpgException refused(String param, String takes, String asked, List<String> names) {
		List<String> nearest = names.stream().distinct()
				.sorted(Comparator
						.comparingInt(n -> asked == null ? 0 : -nearness(asked.toLowerCase(), n.toLowerCase())))
				.limit(NEAREST).toList();
		return new RpgException(ErrorCode.NOT_FOUND,
				(asked == null ? "No " + param + " given" : "No match for " + param + " \"" + asked + "\"")
						+ ": it takes " + takes
						+ (nearest.isEmpty() ? "." : ". Nearest: " + String.join(", ", nearest) + "."));
	}

	private static int nearness(String asked, String name) {
		int same = 0;
		while (same < Math.min(asked.length(), name.length()) && asked.charAt(same) == name.charAt(same)) {
			same++;
		}
		return name.contains(asked) ? Integer.MAX_VALUE : same;
	}
}
