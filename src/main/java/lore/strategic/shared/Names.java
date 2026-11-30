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
	/**
	 * A name begins with an onset and a vowel of its people, so that each people has some hundreds
	 * of beginnings of three letters (code design polish, section 5).
	 */
	private static final List<List<String>> ONSETS = List.of(
			List.of("B", "C", "D", "G", "H", "L", "M", "N", "R", "S", "T", "W", "F", "P", "K", "J"),
			List.of("F", "L", "N", "S", "T", "V", "Y", "R", "M", "C", "G", "H", "P", "D"),
			List.of("B", "D", "G", "K", "M", "N", "T", "H", "V", "R", "S", "F", "Z", "L"),
			List.of("B", "D", "F", "H", "M", "N", "P", "T", "W", "L", "S", "R"),
			List.of("G", "K", "M", "R", "Z", "V", "B", "D", "N", "S", "T", "H", "P", "F"));
	private static final List<List<String>> VOWELS = List.of(List.of("a", "e", "i", "o"), List.of("a", "e", "i", "y"),
			List.of("a", "o", "u", "i"), List.of("a", "i", "o", "u", "e"), List.of("a", "u", "o", "i"));
	private static final List<List<String>> MIDS = List.of(List.of("an", "er", "or", "el", "ul", "ad"),
			List.of("la", "ri", "ne", "th", "sa", "li"), List.of("ak", "un", "ar", "om", "ir"),
			List.of("er", "le", "im", "ob", "ad"), List.of("ga", "ru", "ok", "ur"));
	private static final List<List<String>> ENDS = List.of(
			List.of("d", "n", "ric", "win", "mund", "ton", "ford", "wick", "burg", "helm", "wald", "ley", "bert",
					"stan", "gar", "fred", "cot", "pin", "kin"),
			List.of("el", "uel", "oth", "wen", "dor", "ar", "uin", "orn", "yra", "wyn", "lan", "mir", "ras", "fin",
					"thas", "sil", "nor", "vel", "hael"),
			List.of("ek", "ur", "grim", "dun", "gar", "rak", "dal", "bek", "rim", "nar", "kol", "mok", "thor", "lund",
					"hild", "stur", "vor"),
			List.of("wick", "by", "ham", "low", "mere", "ny", "kin", "ock", "le", "ton", "dle", "rey", "go", "sy"),
			List.of("k", "sh", "g", "rak", "dush", "gol", "th", "nak", "lug", "mash", "zug", "rog", "bur", "tar", "vok",
					"hug", "pash", "fang"));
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
		parts.add(dice.pick(ONSETS.get(people)) + dice.pick(VOWELS.get(people)));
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
