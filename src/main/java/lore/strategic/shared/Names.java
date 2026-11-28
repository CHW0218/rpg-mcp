package lore.strategic.shared;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Dice;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/** Name tables and name generation (spec 2.1, 3 step 11). */
public final class Names {
	private static final List<String> PEOPLES = List.of("Aldmen", "Sylren", "Dwer", "Marshfolk", "Urgash");
	private static final List<List<String>> STARTS = List.of(
			List.of("Al", "Ber", "Cor", "Den", "Ed", "Gar", "Hal", "Mar", "Nor", "Os", "Ren", "Wil"),
			List.of("Ae", "El", "Il", "La", "Lo", "Na", "Sa", "Ti", "Va", "Y"),
			List.of("Bal", "Dur", "Gim", "Kaz", "Nor", "Thr", "Bro", "Kar", "Mor", "Ul"),
			List.of("Bim", "Dob", "Fen", "Hob", "Pip", "Tam", "Wen", "Mil", "Tod", "Nib"),
			List.of("Gor", "Ur", "Zag", "Krul", "Mog", "Sha", "Dur", "Rak", "Bol", "Vor"));
	private static final List<List<String>> MIDS = List.of(List.of("a", "e", "i", "o", "an", "er", "or"),
			List.of("la", "ri", "ne", "th", "sa", "li"), List.of("a", "i", "u", "o", "ak", "un"),
			List.of("a", "o", "i", "er", "le"), List.of("a", "u", "o", "ga", "ru"));
	private static final List<List<String>> ENDS = List.of(
			List.of("d", "n", "r", "ric", "win", "mund", "ton", "ford", "wick", "burg"),
			List.of("el", "iel", "ion", "wen", "dor", "ar", "is"),
			List.of("in", "ur", "grim", "dun", "gar", "rak", "dal"),
			List.of("wick", "by", "ham", "low", "mere", "ny", "kin"),
			List.of("k", "sh", "g", "rak", "dush", "gol", "th"));
	private static final String SUFFIX = " II";

	private Names() {
	}

	public static String people(int people) {
		return PEOPLES.get(people);
	}

	/** A province name: start, a mid with chance 0.5, end. */
	public static String place(World w, int people) {
		return generate(w, people, true);
	}

	/** A person name: start and end only. */
	public static String person(World w, int people) {
		return generate(w, people, false);
	}

	/**
	 * A person name from {@code dice}, not the world's, and not reserved: a local person is
	 * computed, not made (Lore code design stage 6, section 2).
	 */
	public static String person(Dice dice, int people) {
		return join(List.of(dice.pick(STARTS.get(people)), dice.pick(ENDS.get(people))));
	}

	private static String generate(World w, int people, boolean mayHaveMid) {
		List<String> mids = MIDS.get(people);
		List<String> parts = new ArrayList<>();
		parts.add(w.dice.pick(STARTS.get(people)));
		if (mayHaveMid && w.dice.chance(WorldTuning.NAME_MID_CHANCE)) {
			parts.add(w.dice.pick(mids));
		}
		parts.add(w.dice.pick(ENDS.get(people)));
		String name = join(parts);
		for (int tries = 0; w.takenNames.contains(name) && tries < WorldTuning.NAME_RETRIES; tries++) {
			parts.add(parts.size() - 1, w.dice.pick(mids));
			name = join(parts);
		}
		if (w.takenNames.contains(name)) {
			name = name + SUFFIX;
		}
		w.takenNames.add(name);
		return name;
	}

	private static String join(List<String> parts) {
		String s = String.join("", parts);
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** "Kingdom of {capital}" or "Free City of {capital}". */
	public static String landed(RealmKind kind, String capital) {
		return (kind == RealmKind.CITY ? "Free City of " : "Kingdom of ") + capital;
	}

	public static String horde(String leader) {
		return "the " + leader + " Horde";
	}

	public static String company(String leader) {
		return leader + "'s Company";
	}

	public static String rebels(String province) {
		return "the rebels of " + province;
	}
}
