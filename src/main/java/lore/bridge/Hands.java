package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lore.ground.Ground;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.rules.Money;

/**
 * Who is for hire in a town and what they want (code design people, section 1): it follows from the
 * town's state, each hand with the cause that put them there; and the heads of a feud's houses.
 */
final class Hands {
	static final int MOST = 6, PEACE_MONTHS = 24, LOST_MONTHS = 60, NEED = 2, ROUGH_NEED = 3, TENTHS = 10;
	/** What a hand is: stat blocks of the installed content; a rough hand is the first. */
	static final List<String> ANY = blocks("guard", "scout", "tough"), ROUGH = blocks("commoner", "guard"),
			LEVY = blocks("warrior-infantry"), HUNTER = blocks("scout"), TOUGH = blocks("tough");

	/**
	 * One drawn after a town's officers: a role, the cause that put them there, their stat blocks.
	 */
	record Other(Locals.Role role, String cause, List<String> blocks) {
	}

	private Hands() {
	}

	/**
	 * The hands of the town by the table of causes, at most six; then the heads of a feud's houses.
	 */
	static List<Other> of(World w, Province p) {
		Realm owner = w.realm(p.owner);
		List<Event> log = w.log.events();
		List<Other> out = new ArrayList<>(
				List.of(hand("a rough hand of " + p.name + ", no soldier, who asks half a sellsword's wage", ROUGH),
						hand("for hire in " + p.name + ", as in any town", ANY)));
		if (p.fort > 0 || owner != null && owner.capital == p.id) {
			out.add(hand("drawn by the " + (p.fort > 0 ? "fort" : "court") + " of " + p.name, ANY));
		}
		log.stream()
				.filter(e -> e instanceof Event.Peace x && x.month() >= w.month - PEACE_MONTHS
						&& (x.winner() == p.owner || x.loser() == p.owner))
				.reduce((a, b) -> b)
				.map(e -> hand("disbanded from the levy after the peace: " + Dates.line(w, e), LEVY))
				.ifPresent(o -> out.addAll(List.of(o, o)));
		if (Arrays.stream(p.neighbors).anyMatch(n -> w.provinces[n].wild())) {
			out.add(hand("a hunter off the edge of the deep wild", HUNTER));
		}
		List<Event.CompanyLost> lost = log.stream()
				.filter(e -> e instanceof Event.CompanyLost && e.month() >= w.month - LOST_MONTHS)
				.map(e -> (Event.CompanyLost) e).toList();
		int[][] days = lost.isEmpty() ? null : Ground.days(w);
		lost.stream().filter(e -> days[e.province()][p.id] <= Wants.OTHERS_DAYS).reduce((a, b) -> b).ifPresent(e -> out
				.add(hand("a survivor of " + w.realm(e.company()).name + ", lost in " + Dates.line(w, e), ANY)));
		if (p.unrest >= Wants.UNREST) {
			out.add(hand(p.name + " is restless, and a tough finds work in it", TOUGH));
		}
		List<Other> all = new ArrayList<>(out.subList(0, Math.min(MOST, out.size())));
		Troubles.of(p).stream().filter(t -> t.kind() == TroubleKind.FEUD).findFirst()
				.ifPresent(t -> Dens.houses(w, p, t).stream().limit(2)
						.forEach(h -> all.add(new Other(Locals.Role.HEAD, h, List.of(Locals.Role.HEAD.block)))));
		return all;
	}

	/** Each hand's want: a wage, ended by hiring. */
	static List<Wants.Want> wants(World w, Province p) {
		return Locals.hands(w, p).stream()
				.map(h -> new Wants.Want(new Leads.Id(Wants.Kind.GAIN, p.id, "hire-h" + h.index()).toString(),
						Wants.Kind.GAIN, Wants.End.HIRE, Wants.Holder.of(h), need(h),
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

	private static Other hand(String cause, List<String> blocks) {
		return new Other(Locals.Role.SELLSWORD, cause, blocks);
	}

	private static List<String> blocks(String ... names) {
		return Arrays.stream(names).map(n -> Locals.BLOCKS + n).toList();
	}
}
