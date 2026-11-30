package lore.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;

/**
 * One who holds a grievance against another acts on it (CODE-DESIGN-POLISH 4), any actor toward any
 * other: harmed, robbed or a bargain broken, owed coin, or their thing held. After a wait set by
 * its weight and their nature (the wrathful sooner, the patient later) they do one deed: first they
 * ask, coming if the other is in their town, else sending word; then the wrathful promise a sum to
 * whoever makes the other answer for it, the rest tell their town; then they ask once more, and let
 * it lie. It ends with amends given, the debt paid or the thing home.
 */
final class Redress {
	static final String HOW = "redress";
	static final int WAIT_DAYS = 120, DEEDS = 3, BOUNTY_GP = 20;
	static final int HARMED = 4, ROBBED = 3, BROKEN = 3, OWED = 2, HELD = 2;

	/**
	 * {@code who} holds it, {@code key} theirs; {@code by} the key of the other; {@code since} its
	 * minute.
	 */
	record Grievance(String id, People.Who who, String key, String by, String what, int weight, long since) {
	}

	private Redress() {
	}

	/** Every grievance standing, by the ledger's deeds, the wages owed and the things held. */
	static List<Grievance> all(Tx tx, long cid, World w) {
		Ledger ledger = WorldStore.ledger(tx, cid);
		List<Grievance> out = new ArrayList<>();
		for (int i = 0; i < ledger.done.size(); i++) {
			Deeds.Deed d = ledger.done.get(i).deed();
			int weight = d.kind() == Deeds.Kind.HARM ? HARMED
					: d.kind() == Deeds.Kind.TAKE ? ROBBED : Promises.Term.BREAK.word().equals(d.how()) ? BROKEN : 0;
			String by = d.band() ? Things.BAND : d.doer(), to = d.to();
			if (weight > 0 && who(w, to) != null
					&& ledger.done.subList(i + 1, ledger.done.size()).stream().map(Ledger.Done::deed)
							.noneMatch(x -> x.kind() == Deeds.Kind.GIVE && to.equals(x.to())
									&& by.equals(x.band() ? Things.BAND : x.doer()))) {
				out.add(new Grievance("deed" + i, who(w, to), to, by, d.text().strip().replaceAll("\\.$", ""), weight,
						WorldStore.minute(d.month(), d.day())));
			}
		}
		for (Wants.Want x : Hire.owed(tx, cid, w)) {
			String key = x.holder().key(w);
			Binds.all(tx, cid, Binds.Kind.LOCAL).stream().filter(b -> b.worldRef().equals(key)).findFirst()
					.flatMap(b -> tx.queryOne(
							"SELECT left_seq FROM party_membership WHERE character_id = ? AND "
									+ "left_seq IS NOT NULL ORDER BY id DESC LIMIT 1",
							Ref.id(b.engineRef(), Ref.CHARACTER)))
					.ifPresent(r -> out.add(new Grievance(x.id(), who(w, key), key, Things.BAND,
							"left " + Money.format(x.gp() * Money.GP) + " of wages unpaid", OWED, r.lng("left_seq"))));
		}
		for (Things.Thing t : Things.sought(Things.of(tx, cid, w), w)) {
			int taken = Things.taken(ledger, t);
			People.Who owner = who(w, t.owner());
			if (taken != World.NONE && owner.place(w) != World.NONE
					&& (t.holder().equals(Things.BAND) || who(w, t.holder()) != null)
					&& Things.known(tx, cid, owner.place(w), t.owner(), t)) {
				out.add(new Grievance(t.id(), owner, t.owner(), t.holder(), "holds " + Things.name(t), HELD,
						WorldStore.eventMinute(w.log.events().get(taken), taken)));
			}
		}
		return out;
	}

	/** The second of the next deed due by {@code target}, or null. */
	static Long next(Tx tx, long cid, long target) {
		World w = WorldStore.world(tx, cid);
		return (w == null ? List.<Grievance> of() : all(tx, cid, w)).stream().map(g -> due(tx, cid, g) * 60)
				.filter(due -> due > 0 && due <= target).min(Long::compare).orElse(null);
	}

	/**
	 * The deeds due by {@code now} (minutes), done: a line for each, and whether it came to the
	 * band.
	 */
	static List<Map<String, Object>> due(Tx tx, long cid, long now) {
		World w = WorldStore.world(tx, cid);
		List<Map<String, Object>> out = new ArrayList<>();
		for (Grievance g : w == null ? List.<Grievance> of() : all(tx, cid, w)) {
			if (due(tx, cid, g) > 0 && due(tx, cid, g) <= now) {
				Deeds.Deed d = deed(tx, cid, w, g);
				int first = w.log.size();
				WorldStore.act(tx, cid, d);
				WorldSync.months(tx, cid, w, first);
				out.add(Map.of("kind", "COMING", "text", d.text(), "interrupting", d.to().equals(Things.BAND)));
			}
		}
		return out;
	}

	/** What came of grievances against the band from {@code from} to {@code to}, in words. */
	static List<String> came(Tx tx, long cid, long from, long to) {
		return WorldStore.ledger(tx, cid).done
				.stream().map(Ledger.Done::deed).filter(d -> HOW.equals(d.how())
						&& WorldStore.minute(d.month(), d.day()) > from && WorldStore.minute(d.month(), d.day()) <= to)
				.map(Deeds.Deed::text).toList();
	}

	/** When their next deed is due, in minutes; 0 once they have let it lie, or for the dead. */
	private static long due(Tx tx, long cid, Grievance g) {
		long wait = WAIT_DAYS * WorldStore.MINUTES_PER_DAY / g.weight * (temper(g).contains(Trait.PATIENT) ? 2 : 1)
				/ (temper(g).contains(Trait.WRATHFUL) ? 2 : 1);
		long acted = taken(tx, cid, g);
		return acted >= DEEDS || g.who.person() != null && !g.who.person().alive ? 0 : g.since + (acted + 1) * wait;
	}

	private static long taken(Tx tx, long cid, Grievance g) {
		return WorldStore.ledger(tx, cid).done.stream().map(Ledger.Done::deed)
				.filter(d -> HOW.equals(d.how()) && g.id.equals(d.what()) && g.key.equals(d.doer())).count();
	}

	/** Their deed by the rule above, done in their own town, witnessed there and named for them. */
	private static Deeds.Deed deed(Tx tx, long cid, World w, Grievance g) {
		long acted = taken(tx, cid, g);
		int at = g.who.place(w);
		boolean wrathful = temper(g).contains(Trait.WRATHFUL);
		String about = " for what " + (g.by.equals(Things.BAND) ? "the band" : who(w, g.by).said(w)) + " did: " + g.what
				+ ".";
		Deeds.Deed d = acted != 1
				? Deeds.of(tx, cid, w, Deeds.Kind.TELL, g.key, g.by, g.id, 0, 0, World.NONE, 0, HOW,
						(g.by.equals(Things.BAND) && WorldSync.here(tx, cid) == at ? " came and asked amends"
								: " sent word asking amends") + (acted == 0 ? "" : " again") + about,
						Deeds.Seen.NAMED)
				: Deeds.of(tx, cid, w, wrathful ? Deeds.Kind.PROMISE : Deeds.Kind.TELL, g.key, Noun.TOWN + ":" + at,
						g.id, wrathful ? BOUNTY_GP * Money.GP : 0, 0, World.NONE, 0, HOW,
						wrathful ? " promised " + BOUNTY_GP + " gp to whoever makes them answer" + about
								: " told all who would listen" + about,
						Deeds.Seen.NAMED);
		return new Deeds.Deed(d.kind(), d.month(), d.day(), d.who(), d.doer(), d.to(), d.what(), d.coin(), d.amount(),
				at, d.realm(), d.standing(), d.how(), g.who.said(w) + d.text(), d.seen());
	}

	private static Set<Trait> temper(Grievance g) {
		return g.who.local() != null ? g.who.local().temper() : g.who.person().temper;
	}

	/** A person or a local by their key; null for any other. */
	private static People.Who who(World w, String key) {
		return key == null ? null
				: key.startsWith(Noun.PERSON + ":") ? new People.Who(null, w.person(Noun.id(key)))
						: Locals.all(w).stream().filter(l -> l.worldRef().equals(key)).findFirst()
								.map(l -> new People.Who(l, null)).orElse(null);
	}
}
