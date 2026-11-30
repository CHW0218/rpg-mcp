package lore.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.character.RuntimeService;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.dice.RollService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.rules.Money;

/** What the engine's own tools do to the band and the world, heard as the deed it is (POLISH 2). */
final class Moves {
	private Moves() {
	}

	/**
	 * Coin or a thing (its entry) passed: with one of the world, a give or take, where both are.
	 */
	static List<String> passed(Tx tx, long cid, String from, String to, long cp, String entry, String what) {
		World w = WorldStore.world(tx, cid);
		boolean out = band(tx, cid, from);
		People.Who who = w == null || out == band(tx, cid, to) ? null : who(tx, cid, w, out ? to : from);
		if (who == null) {
			return List.of();
		}
		Noun.Someone n = new Noun.Someone(who);
		Kernel.Call c = new Kernel.Call(tx, cid, w, null, null, Bridge.Act.of(out ? "give" : "take", n.key(), null));
		String away = Kernel.away(c, n);
		if (away != null) {
			throw RpgException.notAllowed(away + ": what passes between the band and another passes where both are.");
		}
		Things.Thing t = entry == null ? null : Dealing.thing(c, entry);
		Map<String, Object> m = cp > 0 ? Kernel.carry(c, "", out ? Dealing.gave(c, n, cp) : Dealing.robbed(c, n, cp))
				: !out ? Kernel.carry(c, "", Dealing.took(c, n, t == null ? what : t.id(), t == null ? what : t.what()))
						: t != null ? Dealing.handed(c, who, t) : Kernel.carry(c, "", c.deed(Deeds.Kind.GIVE, n, what,
								0, 0, World.NONE, 0, " gave " + what + " to " + n.name(w) + "."));
		return lines(m);
	}

	/**
	 * A trade (point 1): a price that costs the merchant holds by the Influence rule; the refusal
	 * or null.
	 */
	static Map<String, Object> traded(
		Tx tx, RulesData rules, RollService roller, long cid, String merchant, boolean buying, String what, long listed,
		long price) {
		World w = WorldStore.world(tx, cid);
		People.Who who = w == null || merchant == null ? null : who(tx, cid, w, merchant);
		if (who == null && w != null && price != listed && WorldSync.here(tx, cid) != World.NONE) {
			throw RpgException.notAllowed("A price other than the listed one is agreed with someone of the world: "
					+ "meet the one who trades, and name them as merchant.");
		}
		if (who == null) {
			return null;
		}
		Noun.Someone n = new Noun.Someone(who);
		Kernel.Call c = new Kernel.Call(tx, cid, w, rules, roller, Bridge.Act.of("give", n.key(), null));
		if (buying == price < listed && price != listed) {
			Holder holder = Dealing.holder(w, who);
			Consent.Grounds g = Promising.grounds(c, holder);
			g.worsens().add(Money.format(price) + " in place of the " + Money.format(listed)
					+ (buying ? " asked" : " offered"));
			Promising.bearing(g, Nature.rules(holder.temper(w)), Trait.GRASPING);
			String request = "price " + Money.format(price) + " for " + what;
			Consent.Answer ans = Promising.urge(c, who, n.key(), request, g, g.leans().name(), null);
			if (!ans.yes()) {
				return Promising.no(c, ans, n.key(), request, holder);
			}
		}
		Kernel.carry(c, "", buying ? Dealing.gave(c, n, price) : Dealing.sold(c, n, what, what));
		return null;
	}

	/**
	 * Membership changed (point 1): one of the world joins only on a hire; wages follow the swords.
	 */
	static void joined(Tx tx, long cid, long character, String state) {
		World w = WorldStore.world(tx, cid);
		String ref = Ref.of(Ref.CHARACTER, character);
		if (w == null) {
			return;
		}
		if ("ACTIVE".equals(state) && who(tx, cid, w, ref) != null && !Hire.stands(tx, cid, w, character)) {
			throw RpgException.notAllowed(tx.get("character", character).str("name")
					+ " has not been hired: one of the world joins the band on a wage they agreed to "
					+ "(world ACT promise, terms hire).");
		}
		Promising.wages(tx, cid);
		Market.keep(tx, cid, w); // the keep is for those with the band that day
	}

	/**
	 * A grant (point 1): from an ended fight's fallen, who pay it; an OVERRIDE recorded as the
	 * GM's.
	 */
	static void granted(Tx tx, long cid, String source, String name, long cp, String reason) {
		World w = WorldStore.world(tx, cid);
		if (w != null && "OVERRIDE".equals(source) && cp > 0) {
			WorldStore.act(tx, cid,
					Deeds.of(tx, cid, w, Deeds.Kind.GIVE, Deeds.GM, Things.BAND, null, cp, 0, World.NONE, 0, reason,
							"The game master granted " + name + " " + Money.format(cp) + ": " + reason + ".",
							Deeds.Seen.UNSEEN));
		}
		if (w == null || "OVERRIDE".equals(source) || WorldSync.here(tx, cid) == World.NONE) {
			return;
		}
		List<Row> fallen = !"ENCOUNTER".equals(source) ? List.of() : tx.query("SELECT c.* FROM encounter_participant p "
				+ "JOIN character c ON c.id = p.character_id WHERE p.encounter_id = (SELECT MAX(id) FROM encounter WHERE "
				+ "campaign_id = ? AND status = 'ENDED') AND (p.status = 'DEFEATED' OR c.life_state = 'DEAD') ORDER BY "
				+ "c.id", cid).stream().filter(c -> !RuntimeService.isPartyMember(tx, cid, c.id())).toList();
		long held = fallen.stream().mapToLong(c -> c.lng("money_cp")).sum();
		if (fallen.isEmpty() || cp > held) {
			throw RpgException.notAllowed("Coin and things come from what holds them: from an ended fight, what its "
					+ "fallen carried (" + Money.format(held) + "); what a site or den holds, by the deed (world ACT "
					+ "take); anything else by apply_gm_override, recorded in the world as the game master's grant.");
		}
		for (Row c : fallen) {
			long part = Math.min(cp, c.lng("money_cp"));
			cp -= part;
			tx.update("character", c.id(), Map.of("money_cp", c.lng("money_cp") - part));
		}
	}

	/** A cash flow the game master defines (point 2): none with one of the world, nor the keep. */
	static void flow(Tx tx, long cid, String from, String to, String name) {
		World w = WorldStore.world(tx, cid);
		if (w != null && (who(tx, cid, w, from) != null || who(tx, cid, w, to) != null || Market.KEEP.equals(name))) {
			throw RpgException.notAllowed("A wage or a payment to or from one of the world is a promise: make it by "
					+ "the world's deed (world ACT promise: a hire, or terms for work); the band's keep is the world's.");
		}
	}

	/** The person of the world an engine character stands for, or null. */
	private static People.Who who(Tx tx, long cid, World w, String ref) {
		Binds.Bind b = ref.startsWith(Ref.CHARACTER + ":") ? Binds.byEngine(tx, cid, ref) : null;
		if (b == null || b.kind() != Binds.Kind.PERSON && b.kind() != Binds.Kind.LOCAL) {
			return null;
		}
		return b.kind() == Binds.Kind.PERSON ? new People.Who(null, w.person(Noun.id(b.worldRef())))
				: Hands.find(w, b.worldRef()).map(l -> new People.Who(l, null)).orElse(null);
	}

	private static boolean band(Tx tx, long cid, String ref) {
		return ref.startsWith(Ref.CHARACTER + ":") && RuntimeService.isPartyMember(tx, cid, Ref.id(ref, Ref.CHARACTER));
	}

	/** What a deed's answer says happened: its events, then what followed. */
	static List<String> lines(Map<String, Object> m) {
		List<String> out = new ArrayList<>();
		for (String k : List.of("events", "then")) {
			if (m.get(k) instanceof List<?> l) {
				l.forEach(x -> out.add(String.valueOf(x)));
			}
		}
		return out;
	}
}
