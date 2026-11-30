package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lore.ground.Ground;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.rules.Money;
import java.util.stream.IntStream;

/**
 * Who is for hire in a town and what they want (code design people, section 1): it follows from the
 * town's state, each hand with the cause that put them there; and the heads of a feud's houses.
 */
final class Hands {
	static final int MOST = 6, PEACE_MONTHS = 24, LOST_MONTHS = 60, NEED = 2, ROUGH_NEED = 3, TENTHS = 10;
	/** What a hand is: stat blocks of the installed content; a rough hand is the first. */
	static final List<String> ANY = blocks("guard", "scout", "tough"), ROUGH = blocks("commoner", "guard"),
			LEVY = blocks("warrior-infantry"), HUNTER = blocks("scout"), TOUGH = blocks("tough");

	/** A hand's place by cause, so that none moves with another: those an event fills. */
	static final int LEVY_SLOT = 4, SURVIVOR_SLOT = 7, SLOTS = 8;

	/**
	 * One drawn after a town's officers: a role, its place, the month the event that put them there
	 * happened (else NONE: their term's), the cause, their stat blocks.
	 */
	record Other(Locals.Role role, int index, int since, String cause, List<String> blocks) {
	}

	private Hands() {
	}

	/**
	 * The hands of the town by the table of causes, each in its place, at most six; then the heads
	 * of a feud's houses. {@code events}: the town's {@link #events}.
	 */
	static List<Other> of(World w, Province p, List<Integer> events) {
		Realm owner = w.realm(p.owner);
		List<Other> out = new ArrayList<>(List.of(hand(1, World.NONE,
				"a rough hand of " + p.name + ", no soldier, who asks half a sellsword's wage", ROUGH),
				hand(2, World.NONE, "for hire in " + p.name + ", as in any town", ANY)));
		if (p.fort > 0 || owner != null && owner.capital == p.id) {
			out.add(hand(3, World.NONE, "drawn by the " + (p.fort > 0 ? "fort" : "court") + " of " + p.name, ANY));
		}
		for (int slot : List.of(LEVY_SLOT, LEVY_SLOT + 1, SURVIVOR_SLOT)) {
			int at = arose(w, slot, w.month, events);
			Event e = at == World.NONE ? null : w.log.events().get(at);
			if (e != null) {
				out.add(slot == SURVIVOR_SLOT
						? hand(slot, e.month(),
								"a survivor of " + w.realm(e.company()).name + ", lost in " + Dates.line(w, e), ANY)
						: hand(slot, e.month(), "disbanded from the levy after the peace: " + Dates.line(w, e), LEVY));
			}
		}
		if (Arrays.stream(p.neighbors).anyMatch(n -> w.provinces[n].wild())) {
			out.add(hand(6, World.NONE, "a hunter off the edge of the deep wild", HUNTER));
		}
		if (p.unrest >= Wants.UNREST) {
			out.add(hand(8, World.NONE, p.name + " is restless, and a tough finds work in it", TOUGH));
		}
		out.sort(Comparator.comparingInt(Other::index));
		List<Other> all = new ArrayList<>(out.subList(0, Math.min(MOST, out.size())));
		Troubles.of(p).stream().filter(t -> t.kind() == TroubleKind.FEUD).findFirst()
				.ifPresent(t -> Dens.houses(w, p, t).stream().limit(2)
						.forEach(h -> all.add(new Other(Locals.Role.HEAD,
								(int) all.stream().filter(o -> o.role() == Locals.Role.HEAD).count() + 1, t.since(), h,
								List.of(Locals.Role.HEAD.block)))));
		return all;
	}

	/**
	 * The events that put hands and heads in the town: peaces of its owner, companies lost near,
	 * its feuds begun and ended; in order.
	 */
	static List<Integer> events(World w, Province p) {
		int[][] days = Ground.days(w);
		return IntStream.range(0, w.log.size()).filter(i -> switch (w.log.events().get(i)) {
		case Event.Peace x -> x.winner() == p.owner || x.loser() == p.owner;
		case Event.CompanyLost x -> days[x.province()][p.id] <= Wants.OTHERS_DAYS;
		case Event.TroubleBegan x -> x.province() == p.id && x.kind() == TroubleKind.FEUD;
		case Event.TroubleEnded x -> x.province() == p.id && x.kind() == TroubleKind.FEUD;
		default -> false;
		}).boxed().toList();
	}

	/**
	 * The event that put hand {@code slot} there at {@code month}: the last peace of two years, or
	 * company lost of five; NONE if none; MIN_VALUE for a place no event fills.
	 */
	static int arose(World w, int slot, int month, List<Integer> events) {
		boolean levy = slot == LEVY_SLOT || slot == LEVY_SLOT + 1;
		return !levy && slot != SURVIVOR_SLOT ? Integer.MIN_VALUE : events.reversed().stream().filter(i -> {
			Event e = w.log.events().get(i);
			return e.month() <= month && e.month() >= month - (levy ? PEACE_MONTHS : LOST_MONTHS)
					&& (levy ? e instanceof Event.Peace : e instanceof Event.CompanyLost);
		}).findFirst().orElse(World.NONE);
	}

	/** The month the town's feud stood at {@code month} began, or NONE. */
	static int feud(World w, int month, List<Integer> events) {
		return events.reversed().stream().map(w.log.events()::get)
				.filter(e -> e.month() <= month && (e instanceof Event.TroubleBegan || e instanceof Event.TroubleEnded))
				.findFirst().map(e -> e instanceof Event.TroubleBegan ? e.month() : World.NONE).orElse(World.NONE);
	}

	/** Each hand's want: a wage, ended by hiring. */
	static List<Wants.Want> wants(World w, Province p) {
		return Locals.hands(w, p).stream()
				.map(h -> new Wants.Want(new Leads.Id(Wants.Kind.GAIN, p.id, "hire-h" + h.index()).toString(),
						Wants.Kind.GAIN, Wants.End.HIRE, Holder.of(h), need(h),
						"a wage of " + Money.format(asks(w, h)) + " a day", h.cause(), p.id, 0, null, null,
						"they stay idle in " + p.name, List.of()))
				.toList();
	}

	/** How much they need the work: more for a rough hand or a disbanded levy. */
	static int need(Locals.Local h) {
		return h.rough() || h.block().equals(LEVY.getFirst()) ? ROUGH_NEED : NEED;
	}

	/**
	 * A day's wage the hand asks, in cp: a sellsword's, half for a rough hand, a tenth more if
	 * grasping.
	 */
	static long asks(World w, Locals.Local hand) {
		long cp = Market.wageCp(w.provinces[hand.province()], Wants.SWORD_GP * Money.GP) / (hand.rough() ? 2 : 1);
		return Nature.rules(hand.temper()).contains(Nature.rule(Trait.GRASPING)) ? cp + cp / TENTHS : cp;
	}

	private static Other hand(int slot, int since, String cause, List<String> blocks) {
		return new Other(Locals.Role.SELLSWORD, slot, since, cause, blocks);
	}

	private static List<String> blocks(String ... names) {
		return Arrays.stream(names).map(n -> Locals.BLOCKS + n).toList();
	}

	/**
	 * A place whose holder was hired away or died is held anew a season later: a new term, as an
	 * office's, and a new person drawn for it.
	 */
	static int filled(World w, Province p, Locals.Role r, int index, int since) {
		for (Integer v; (v = w.vacated.get(key(p.id, r, index, since))) != null
				&& w.month >= v + WorldTuning.MONTHS_PER_SEASON;) {
			since = v + WorldTuning.MONTHS_PER_SEASON;
		}
		return since;
	}

	static String key(int province, Locals.Role role, int index, int since) {
		return "local:p" + province + ":" + role.name().toLowerCase() + (index > 0 ? index : "") + ":" + since;
	}

	/** A local by key: the present holder, or one whose place was held anew after them. */
	static Optional<Locals.Local> find(World w, String key) {
		if (key == null || !key.startsWith("local:p")) {
			return Optional.empty();
		}
		Province p = w.provinces[Integer.parseInt(key.split(":")[1].substring(1))];
		List<Locals.Local> set = Locals.set(w, p);
		int since = Integer.parseInt(key.substring(key.lastIndexOf(':') + 1));
		return set.stream().filter(l -> l.worldRef().equals(key)).findFirst()
				.or(() -> set.stream().filter(l -> key.equals(key(p.id, l.role(), l.index(), since))).findFirst()
						.map(l -> Locals.local(w, p, l.role(), l.index(), since, List.of(l.block()), l.cause(),
								new Locals.Drawn(w, p))));
	}
}
