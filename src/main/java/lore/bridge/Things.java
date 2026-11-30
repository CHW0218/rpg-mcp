package lore.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.content.ContentService;
import se.hirt.mcp.rpg.inventory.InventoryService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;

/**
 * Things (code design kernel, A0): what a site holds is the world's; a thing taken is an engine
 * item, defined as campaign content with its origin and its owner in its own text, held in an
 * inventory and passed by the engine's own transfer and trade. Held by one who does not own it, a
 * thing is stolen: there is no flag. Unowned, whoever takes it owns it.
 */
final class Things {
	static final String BAND = "band", NOBODY = "", THING = "lore_thing", OWNER = "owner";

	/**
	 * A thing by its id {@code e{site's cause}-{n}}: what it is, its province (NONE while held),
	 * holder and owner keys, the office that buys such things, its worth, what its owner gives to
	 * have it back, where it lies, and its inventory entry (null while in its site).
	 */
	record Thing(String id, String what, int province, String holder, String owner, String buyer, int worth, int owed,
			String lies, String entry) {
		boolean stolen() {
			return !owner.equals(NOBODY) && !owner.equals(holder) && !(owner.equals(BAND) && holder.equals(BAND));
		}
	}

	private Things() {
	}

	/** The things the engine's inventories hold, then each relic and thing still in its site. */
	static List<Thing> of(Tx tx, long cid, World w) {
		List<Thing> out = new ArrayList<>();
		for (Row r : tx.query(
				"SELECT e.id, e.character_id, c.payload_json FROM inventory_entry e JOIN custom_content c "
						+ "ON c.id = e.custom_content_id WHERE e.campaign_id = ? AND e.character_id IS NOT NULL ORDER BY e.id",
				cid)) {
			Map<String, Object> p = r.map("payload_json");
			if (p.get(THING) instanceof String id) {
				String holder = holder(tx, cid, r.lng("character_id"));
				out.add(new Thing(id, (String) p.get("description"), World.NONE, holder, (String) p.get(OWNER),
						(String) p.get("buyer"), (int) (((Number) p.get("cost_cp")).longValue() / Money.GP),
						((Number) p.get("owed")).intValue(),
						holder.equals(BAND) ? "the band carries it" : "is held by another",
						Ref.of("inventory", r.id())));
			}
		}
		out.addAll(lying(w, WorldStore.ledger(tx, cid)));
		return out;
	}

	/** Each relic, and each thing of a site a deed touched, that still lies in its site. */
	static List<Thing> lying(World w, Ledger ledger) {
		List<Thing> out = new ArrayList<>();
		for (Province p : w.provinces) {
			for (Place site : Ground.places(w, p.id)) {
				if (site.cause() == World.NONE || Relics.of(w, site).isEmpty() && !touched(ledger, site.cause())
						|| emptied(ledger, site)) {
					continue;
				}
				inSite(w, site).stream()
						.filter(t -> ledger.done.stream()
								.noneMatch(d -> d.deed().kind() == Deeds.Kind.TAKE && t.id.equals(d.deed().what())))
						.forEach(out::add);
			}
		}
		return out;
	}

	/** What the site holds, each thing by its id. */
	static List<Thing> inSite(World w, Place site) {
		List<Holds.Thing> things = Holds.of(w, site, false).things();
		List<Thing> out = new ArrayList<>();
		for (int i = 0; i < things.size(); i++) {
			Holds.Thing t = things.get(i);
			out.add(new Thing("e" + site.cause() + "-" + (i + 1), t.what(), site.province(),
					Noun.SITE + ":" + site.cause(),
					t.claimant() == World.NONE ? NOBODY : Noun.PERSON + ":" + t.claimant(), t.buyer(), t.worth(),
					t.owed(), "lies in the " + site.name(), null));
		}
		return out;
	}

	/** The band, or the world's key of the one an engine character stands for. */
	private static String holder(Tx tx, long cid, long character) {
		if (se.hirt.mcp.rpg.character.RuntimeService.isPartyMember(tx, cid, character)) {
			return BAND;
		}
		Binds.Bind b = Binds.byEngine(tx, cid, Ref.of(Ref.CHARACTER, character));
		return b == null ? Ref.of(Ref.CHARACTER, character) : b.worldRef();
	}

	/**
	 * A thing taken out of its site: defined as a campaign item with its origin and whose it is,
	 * and granted to the band as loot found in the world; unowned, it becomes the band's.
	 */
	static void found(Kernel.Call c, Thing t, String pc) {
		Row campaign = c.tx().get("campaign", c.cid());
		String name = t.what.split("[,(;]")[0].trim() + " (" + t.id + ")";
		ContentService.define(c.tx(), c.rules(), campaign, c.cid(), "ITEM", name, null, t.what, "VALUABLE",
				(long) t.worth * Money.GP, 0.0, Map.of("valuable", true, THING, t.id, OWNER,
						t.owner.equals(NOBODY) ? BAND : t.owner, "buyer", t.buyer, "owed", t.owed),
				List.of(), "MECHANICAL_CONSEQUENCE");
		InventoryService.grant(c.tx(), c.rules(), campaign, c.cid(), pc, List.of(Map.of("item", name, "quantity", 1)),
				null, "WORLD", "taken from " + t.lies.replace("lies in ", ""));
	}

	/**
	 * What a site holds, or one thing of it: each becomes an engine item and the coin loot found;
	 * unowned it is anyone's, owned it is a wrong to its owner.
	 */
	static Map<String, Object> empty(Kernel.Call c, Place site, Thing t) {
		World w = c.w();
		if (emptied(c.ledger(), site)) {
			return Kernel.nothing("nothing is left in the " + site.name() + ": the band emptied it");
		}
		Holds holds = Holds.of(w, site, false);
		long coin = t == null ? holds.coin() * Money.GP : 0;
		List<Thing> taken = inSite(w, site).stream().filter(x -> t == null || x.id.equals(t.id)).toList();
		Thing owned = taken.stream().filter(x -> x.owner.startsWith(Noun.PERSON)).findFirst().orElse(null);
		Realm r = owned == null ? null : People.serving(w, w.person(Noun.id(owned.owner)));
		Map<String, Object> m = Kernel.carry(c, t == null ? "emptied" : "taken",
				c.deed(Deeds.Kind.TAKE, new Noun.Site(site), t == null ? null : t.id, coin, 0,
						r == null ? World.NONE : r.id, r == null ? 0 : Follow.wronged(w.person(r.ruler).temper),
						t == null
								? " emptied the " + site.name()
										+ (c.a().how() == null ? "." : " (" + c.a().how() + ").")
								: " took " + t.what + " from the " + site.name() + "."));
		taken.forEach(x -> found(c, x, Dealing.pc(c)));
		if (coin > 0) {
			InventoryService.grant(c.tx(), c.rules(), Dealing.campaign(c), c.cid(), Dealing.pc(c), List.of(), coin,
					"WORLD", "found in the " + site.name());
		}
		m.put("found", t == null ? holds.view() : Map.of("things", List.of(t.what)));
		return m;
	}

	/** The event by which the band last took it out of another's hands, or NONE. */
	static int taken(Ledger ledger, Thing t) {
		return ledger.done.stream()
				.filter(d -> d.deed().band() && d.deed().kind() == Deeds.Kind.TAKE
						&& (t.id.equals(d.deed().what()) || d.deed().what() == null && String.valueOf(d.deed().to())
								.equals(Noun.SITE + ":" + t.id.substring(1, t.id.indexOf('-')))))
				.map(Ledger.Done::event).reduce((a, b) -> b).orElse(World.NONE);
	}

	/**
	 * Whether one at {@code place} known by {@code key} knows the thing is not the band's: they
	 * know its taking.
	 */
	static boolean known(Tx tx, long cid, int place, String key, Thing t) {
		int taken = taken(WorldStore.ledger(tx, cid), t);
		return t.stolen() && taken != World.NONE && Knowledge.of(tx, cid, place, World.NONE, key, false).has(taken);
	}

	/** Whether a deed named the site or one of its things. */
	private static boolean touched(Ledger ledger, int cause) {
		return ledger.done.stream().anyMatch(d -> (Noun.SITE + ":" + cause).equals(d.deed().to())
				|| d.deed().what() != null && d.deed().what().startsWith("e" + cause + "-"));
	}

	/** Whether the band took what the site held. */
	static boolean emptied(Ledger ledger, Place site) {
		return ledger.done.stream().anyMatch(d -> d.deed().kind() == Deeds.Kind.TAKE && d.deed().what() == null
				&& (Noun.SITE + ":" + site.cause()).equals(d.deed().to()));
	}

	/** The thing's name without its tale, as a sentence begins it. */
	static String name(Thing t) {
		String n = t.what.contains(" (") ? t.what.substring(0, t.what.indexOf(" (")) : t.what;
		return Character.toUpperCase(n.charAt(0)) + n.substring(1);
	}

	/** "{what} (id); the {buyer} buys such things", and whose it is when not the band's. */
	static String said(World w, Thing t) {
		return t.what + " (" + t.id + "); the " + t.buyer + " buys such things"
				+ (t.stolen() && t.owner.startsWith(Noun.PERSON) ? "; it is " + w.person(Noun.id(t.owner)).name + "'s"
						: "");
	}

	/**
	 * What its owner would have back (code design kernel, A3 row 4: a want stands): each thing held
	 * by another than its living owner.
	 */
	static List<Thing> sought(List<Thing> things, World w) {
		return things.stream()
				.filter(t -> t.stolen() && t.owner.startsWith(Noun.PERSON) && w.person(Noun.id(t.owner)).alive)
				.toList();
	}
}
