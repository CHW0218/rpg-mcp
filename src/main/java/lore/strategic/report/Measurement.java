package lore.strategic.report;

import java.util.Locale;

/** One measured value of a run with its target range (spec 13). */
public record Measurement(String name, double value, double low, double high) {

	public boolean pass() {
		return value >= low && value <= high;
	}

	public String target() {
		return String.format(Locale.ROOT, "%.2f - %.2f", low, high);
	}

	public String line() {
		return String.format(Locale.ROOT, "%-52s %10.2f   target %-15s %s", name, value, target(), verdict(pass()));
	}

	static String verdict(boolean pass) {
		return pass ? "PASS" : "FAIL";
	}
}
