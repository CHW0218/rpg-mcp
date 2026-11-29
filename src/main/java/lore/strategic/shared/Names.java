package lore.strategic.shared;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import lore.strategic.model.Dice;
import lore.strategic.model.RealmKind;
import lore.strategic.model.SeededDice;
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
	/** Names alike in this many first letters are too alike (code design sight, section 5). */
	private static final int ALIKE_LETTERS = 3;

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
		return join(parts(dice, people, false));
	}

	/**
	 * The name, or one redrawn when it shares its first three letters with one of {@code others}
	 * (code design sight, section 5). A redraw uses dice of its own, seeded by the world and the
	 * name, and is kept in {@code redrawnNames}, not {@code takenNames}, so the world's draws, and
	 * with them its history, stay as they were.
	 */
	public static String unlike(World w, String name, int people, boolean place, List<String> others) {
		return alike(name, others) ? redraw(w, name, people, place, others) : name;
	}

	private static String redraw(World w, String name, int people, boolean place, List<String> others) {
		Dice own = new SeededDice(w.seed ^ name.hashCode());
		Predicate<String> given = n -> w.takenNames.contains(n) || w.redrawnNames.contains(n);
		String out = draw(own, given, people, place);
		for (int tries = 0; tries < WorldTuning.NAME_RETRIES && alike(out, others); tries++) {
			out = draw(own, given, people, place);
		}
		w.redrawnNames.add(out);
		return out;
	}

	private static boolean alike(String name, List<String> others) {
		return others.stream().anyMatch(o -> o.regionMatches(true, 0, name, 0, ALIKE_LETTERS));
	}

	/** Start, a mid with chance 0.5 if it may have one, end. */
	private static List<String> parts(Dice dice, int people, boolean mayHaveMid) {
		List<String> parts = new ArrayList<>();
		parts.add(dice.pick(STARTS.get(people)));
		if (mayHaveMid && dice.chance(WorldTuning.NAME_MID_CHANCE)) {
			parts.add(dice.pick(MIDS.get(people)));
		}
		parts.add(dice.pick(ENDS.get(people)));
		return parts;
	}

	/** A name drawn by the world's dice; one already given by a redraw is redrawn in turn. */
	private static String generate(World w, int people, boolean mayHaveMid) {
		String name = draw(w.dice, w.takenNames::contains, people, mayHaveMid);
		w.takenNames.add(name);
		return w.redrawnNames.contains(name) ? redraw(w, name, people, mayHaveMid, List.of()) : name;
	}

	/** A name not taken: mids are added while it is, then " II". */
	private static String draw(Dice dice, Predicate<String> taken, int people, boolean mayHaveMid) {
		List<String> parts = parts(dice, people, mayHaveMid);
		String name = join(parts);
		for (int tries = 0; taken.test(name) && tries < WorldTuning.NAME_RETRIES; tries++) {
			parts.add(parts.size() - 1, dice.pick(MIDS.get(people)));
			name = join(parts);
		}
		return taken.test(name) ? name + SUFFIX : name;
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
