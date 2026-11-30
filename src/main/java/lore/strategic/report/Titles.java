package lore.strategic.report;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.WeakHashMap;
import lore.strategic.model.Cause;
import lore.strategic.model.Event;
import lore.strategic.model.PowerEvents;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/**
 * The names of wars, battles and towns taken, computed from the log and the same every time (code
 * design sight, section 2).
 */
public final class Titles {
	private static final List<String> ORDINALS = List.of("", "", "Second ", "Third ", "Fourth ", "Fifth ", "Sixth ",
			"Seventh ", "Eighth ", "Ninth ", "Tenth ");
	private static final List<String> SUFFIXES = List.of("st ", "nd ", "rd ");
	private static final int DECIMAL = 10;
	/**
	 * The fallen of a battle called a slaughter; a rout of WorldTuning.NOTABLE_BATTLE_LOSSES is
	 * named for it.
	 */
	private static final int SLAUGHTER_LOSSES = 3000;
	/**
	 * Months between one battle or fall and the next of its group; members that make "the Battles
	 * of".
	 */
	private static final int GROUP_MONTHS = 36, GROUP_NAMED = 3;

	private Titles() {
	}

	/**
	 * The name of a war begun, a battle or a town taken, "the Second ..." after the first of its
	 * name; empty for any other event. Made for the whole log at once and kept until it grows.
	 */
	public static String of(World w, Event e) {
		synchronized (CACHE) {
			Named named = CACHE.get(w);
			if (named == null || named.size() != w.log.size()) {
				named = new Named(w.log.size(), names(w));
				CACHE.put(w, named);
			}
			return named.names().getOrDefault(e, "");
		}
	}

	/** Looked up by world, never iterated. */
	private static final Map<World, Named> CACHE = new WeakHashMap<>();

	private record Named(int size, Map<Event, String> names) {
	}

	/** "the " or "{person}'s ", and what follows the ordinal. */
	private record Name(String owner, String noun) {
	}

	/**
	 * Battles in one province, and falls of one town, that follow one another within GROUP_MONTHS
	 * between the same two sides are one group, named at each member from the group so far: "the
	 * Battles of" from its third, the outcome's name for a battle graver than those before it;
	 * ordinals count groups. A minor event has no name.
	 */
	private static Map<Event, String> names(World w) {
		List<Event> log = w.log.events();
		List<List<Integer>> groups = new ArrayList<>();
		Map<String, List<Integer>> open = new HashMap<>();
		for (int i = 0; i < log.size(); i++) {
			Event e = log.get(i);
			String key = e.minor() ? null : switch (e) {
			case Event.Battle x -> "battle " + x.province();
			case Event.SiegeWon x -> "fall " + x.province();
			case Event.WarDeclared x -> "";
			case Event.PretenderRose x -> "";
			case Event.Incursion x -> "";
			case PowerEvents.Raided _,PowerEvents.Slain _ -> "";
			case PowerEvents.Hunted x -> "hunt " + x.power();
			default -> null;
			};
			List<Integer> group = key == null || key.isEmpty() ? null : open.get(key);
			if (group != null && joins(log, group, e)) {
				group.add(i);
			} else if (key != null) {
				group = new ArrayList<>(List.of(i));
				groups.add(group);
				open.put(key, group);
			}
		}
		Map<Event, String> out = new IdentityHashMap<>();
		Map<Name, Integer> count = new HashMap<>();
		for (List<Integer> group : groups) {
			Map<Name, String> given = new HashMap<>();
			for (int k = 0; k < group.size(); k++) {
				// Named from the group so far: a name once given stays as the log grows.
				out.put(log.get(group.get(k)),
						given.computeIfAbsent(name(w, log, group.subList(0, k + 1), group.get(k)),
								n -> n.owner() + ordinal(count.merge(n, 1, Integer::sum)) + n.noun()));
			}
		}
		return out;
	}

	/** Within GROUP_MONTHS of the group's last, between the group's two sides. */
	private static boolean joins(List<Event> log, List<Integer> group, Event e) {
		if (e.month() - log.get(group.getLast()).month() > GROUP_MONTHS) {
			return false;
		}
		Set<Integer> sides = new TreeSet<>();
		for (int i : group) {
			sides.addAll(sides(log.get(i)));
		}
		return e instanceof Event.Battle ? sides.equals(new TreeSet<>(sides(e)))
				: sides.size() < 2 || sides.containsAll(sides(e));
	}

	private static List<Integer> sides(Event e) {
		return e instanceof Event.Battle x ? List.of(x.winner(), x.loser()) : List.of(e.realm());
	}

	private static Name name(World w, List<Event> log, List<Integer> group, int at) {
		return switch (log.get(at)) {
		case Event.WarDeclared x -> new Name("the ",
				"War of " + (x.province() == World.NONE || x.cause() == Cause.SUBJUGATE || x.cause() == Cause.THRONE
						? w.realm(x.attacker()).nameAt(x.month()) + " and " + w.realm(x.defender()).nameAt(x.month())
						: w.provinces[x.province()].name));
		case Event.PretenderRose x -> new Name(w.person(x.pretender()).name + "'s ", "Rising");
		case Event.Incursion x -> new Name("the ", w.realm(x.horde()).name.substring("the ".length()) + " Wars");
		case Event.Battle x -> {
			int gravest = group.getFirst();
			for (int i : group) {
				gravest = ((Event.Battle) log.get(i)).losses() > ((Event.Battle) log.get(gravest)).losses() ? i
						: gravest;
			}
			Name outcome = at == gravest ? outcome(w, log, x, at) : null;
			yield outcome != null ? outcome
					: new Name("the ", (group.size() >= GROUP_NAMED ? "Battles of " : "Battle of ") + place(w, x));
		}
		case Event.SiegeWon x -> new Name("the ",
				(x.sacked() ? "Sack of " : group.size() >= GROUP_NAMED ? "Struggle for " : "Fall of ") + place(w, x));
		// Counted by the beast that burned it: "the Third Burning" was read as three by one (POLISH 3).
		case PowerEvents.Raided x -> new Name(w.powers.get(x.power()).name + "'s ", "Burning of " + place(w, x));
		case PowerEvents.Hunted x -> new Name("the ", "Hunt for " + w.powers.get(x.power()).name);
		case PowerEvents.Slain x -> new Name("the ", "Death of " + w.powers.get(x.power()).name);
		default -> throw new IllegalStateException(log.get(at).toString());
		};
	}

	/**
	 * "{leader}'s Fall", "the Slaughter at", "the Rout at", or null; a leader killed is logged
	 * after.
	 */
	private static Name outcome(World w, List<Event> log, Event.Battle x, int at) {
		for (int i = at + 1; x.leaderKilled() && i < log.size() && log.get(i).month() == x.month(); i++) {
			if (log.get(i) instanceof Event.LeaderKilled k && k.province() == x.province()) {
				return new Name(w.person(k.person()).name + "'s ", "Fall");
			}
		}
		boolean rout = x.outcome() == Event.Outcome.ROUT && x.losses() >= WorldTuning.NOTABLE_BATTLE_LOSSES;
		return x.losses() >= SLAUGHTER_LOSSES ? new Name("the ", "Slaughter at " + place(w, x))
				: rout ? new Name("the ", "Rout at " + place(w, x)) : null;
	}

	private static String place(World w, Event e) {
		return w.provinces[e.province()].name;
	}

	/** "", "Second ", ..., "Tenth ", "11th ", "21st ", "22nd ". */
	private static String ordinal(int n) {
		if (n < ORDINALS.size()) {
			return ORDINALS.get(n);
		}
		int last = n % DECIMAL;
		boolean teen = n % (DECIMAL * DECIMAL) / DECIMAL == 1;
		return n + (teen || last == 0 || last > SUFFIXES.size() ? "th " : SUFFIXES.get(last - 1));
	}
}
