package lore.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.rules.Money;

/**
 * The deeds that do what a want asked (code design kernel, A2, A3): a den ended, a siege moved,
 * word carried, work by the day reported. Each row names the want it met and what that want gave
 * then, so that its holder owes it once they know (Promises, Follow).
 */
final class Work {
	static final int MAX_STIR = 20, MAX_SIEGE_MONTHS = 3, LAIR_STANDING = 5, SETTLE_STANDING_PER_SEVERITY = 5;
	/**
	 * News worth (code design people, section 2): a gold piece a day ahead, at most 20; a closed
	 * matter 40.
	 */
	static final int GP_A_DAY = 1, MOST_OPEN = 20, CLOSED_GP = 40;
	static final String DECEPTION = "Deception";

	private Work() {
	}

	/**
	 * A den ended by what happened (its foes dead or fled: Foes; a feud's heads at peace: peace):
	 * its trouble or lair ends, and the want it caused with it.
	 */
	static Map<String, Object> end(Kernel.Call c, Noun.Den d) {
		World w = c.w();
		Province p = w.provinces[d.province()];
		boolean lair = d.trouble() == null;
		Wants.Want want = met(c, d);
		String how = c.a().how() == null ? "." : " (" + c.a().how() + ").";
		String text = lair ? " cleared the lair in " + p.name + how : switch (d.trouble()) {
		case BANDITS -> " made the roads of " + p.name + " safe";
		case BEASTS -> " hunted out the beasts of " + p.name;
		case FEUD -> " settled the feud in " + p.name;
		} + how;
		int standing = want == null || want.payer() == null ? 0
				: lair ? LAIR_STANDING : SETTLE_STANDING_PER_SEVERITY * (want.weight() - 1);
		long cp = done(c, want, w.log.size(), c.here(), standing);
		return Kernel.carry(c, "ended: " + d.name(w), c.deed(Deeds.Kind.HARM, d, want == null ? null : want.id(), cp, 0,
				want == null || want.payer() == null ? World.NONE : want.payer().id, standing, text));
	}

	/**
	 * The want's quest, promised or made now for its standing offer, marked done by {@code event}
	 * (or, with none, at {@code here}); returns what it gives, or 0 for no want.
	 */
	private static long done(Kernel.Call c, Wants.Want want, int event, int here, int standing) {
		if (want == null || want.gp() == 0) {
			return 0;
		}
		Promises.Work open = Promises.open(c.tx(), c.cid(), want.id());
		if (open == null) {
			Promises.quest(c.tx(), c.cid(), c.w(), want, want.gp() * Money.GP, "ACCEPTED");
			open = Promises.open(c.tx(), c.cid(), want.id());
		}
		Promises.set(c.tx(), c.cid(), new Promises.Work(open.quest(), open.want(), open.status(), open.cp(),
				open.paid(), open.payer(), open.from(), standing, event, here), "ACCEPTED");
		return open.cp();
	}

	/**
	 * The want a den's end meets: the one named, else the one the band promised, else the den's own
	 * town's; or null.
	 */
	private static Wants.Want met(Kernel.Call c, Noun.Den d) {
		Knowledge k = Knowledge.party(c.tx(), c.cid());
		String named = c.a().what();
		List<String> ids = new ArrayList<>(
				named != null && named.matches("[a-z]+:p\\d+:.+") ? List.of(named) : List.of());
		Promises.of(c.tx(), c.cid()).stream().filter(Promises.Work::open).map(Promises.Work::want).forEach(ids::add);
		Wants.of(k, d.province()).stream().map(Wants.Want::id).forEach(ids::add);
		return ids.stream().map(id -> Wants.find(k, id)).filter(x -> x != null && ends(x, d)).findFirst().orElse(null);
	}

	private static boolean ends(Wants.Want x, Noun.Den d) {
		Leads.Id id = Leads.Id.parse(x.id());
		return id.place() == d.province() && (d.trouble() == null ? id.end() == Wants.End.CLEAR
				: id.end() == Wants.End.SETTLE && id.tag().equalsIgnoreCase(d.trouble().name()));
	}

	/** harm a host at a siege: the besieger held back, or the besieged hurried to their fall. */
	static Map<String, Object> siege(Kernel.Call c, Noun.Group g) {
		Province p = c.w().provinces[c.here()];
		Deeds.check(c.a().amount() != null && c.a().amount() > 0 && c.a().amount() <= MAX_SIEGE_MONTHS, "amount",
				"amount is how many months the siege is moved: 1 to " + MAX_SIEGE_MONTHS + ".");
		boolean besieger = p.siege.besieger == g.realm().id;
		return Kernel.carry(c, besieger ? "the siege is held back" : "the siege is hastened",
				c.deed(Deeds.Kind.HARM, g, null, 0, besieger ? -c.a().amount() : c.a().amount(), World.NONE, 0,
						(besieger ? " held back the siege of " : " hastened the siege of ") + p.name + "."));
	}

	/** tell a want's id: the deed that met it told. */
	static Map<String, Object> report(Kernel.Call c, Noun n, String want) {
		return c.ledger().done.stream()
				.filter(x -> x.deed().band() && want.equals(x.deed().what()) && x.event() != World.NONE)
				.reduce((a, b) -> b)
				.map(x -> tell(c, n, new Noun.Matter(x.event(), Dates.line(c.w(), c.w().log.events().get(x.event())))))
				.orElse(Kernel.nothing("the band has done nothing for " + want + " to tell of"));
	}

	/**
	 * An event the band knows (its line, or a part of it only one has), or a matter it does not.
	 */
	static Noun.Matter known(se.hirt.mcp.rpg.persistence.Tx tx, long cid, String about) {
		Knowledge party = Knowledge.party(tx, cid);
		World w = party.w();
		List<Knowledge.Known> known = new ArrayList<>(party.events());
		party.ledger().done.stream().filter(d -> d.event() != World.NONE && !party.has(d.event()))
				.forEach(d -> known.add(new Knowledge.Known(d.event(), Knowledge.How.SAW,
						Dates.line(w, w.log.events().get(d.event())), 0, 0)));
		// A deed of the band's not seen by its name is told as others know it (Kernel.said).
		party.ledger().done
				.stream().filter(
						d -> d.event() != World.NONE && d.deed().band())
				.forEach(
						d -> known
								.add(new Knowledge.Known(d.event(), Knowledge.How.SAW,
										Dates.when(w, w.log.events().get(d.event())) + ": "
												+ Traces.told(w, d.deed(), (Event.Deed) w.log.events().get(d.event())),
										0, 0)));
		String a = about.toLowerCase();
		List<Knowledge.Known> match = known.stream().filter(k -> k.line().toLowerCase().equals(a)).toList();
		match = match.isEmpty() ? known.stream().filter(k -> k.line().toLowerCase().contains(a)).toList() : match;
		return match.stream().map(Knowledge.Known::event).distinct().count() == 1
				? new Noun.Matter(match.getFirst().event(), match.getFirst().line())
				: new Noun.Matter(World.NONE, about);
	}

	/**
	 * tell an event: it arrives here now, told to {@code n}; word a court wanted carried is
	 * carried, and news that a hearer wants and has not had is worth what it is ahead of the road.
	 */
	static Map<String, Object> tell(Kernel.Call c, Noun n, Noun.Matter m) {
		World w = c.w();
		Event e = w.log.events().get(m.event());
		Knowledge party = Knowledge.party(c.tx(), c.cid());
		Wants.Want word = e.namedProvinces().stream().flatMap(q -> Wants.of(party, q).stream())
				.filter(x -> x.end() == Wants.End.TELL && x.id().endsWith("-e" + m.event()) && x.where() == c.here())
				.findFirst().orElse(null);
		Wants.Want news = word == null && n instanceof Noun.Someone s ? worth(c, s.who(), m.event()) : null;
		done(c, word, World.NONE, c.here(), 0);
		Deeds.Deed told = Deeds.of(c.tx(), c.cid(), w, Deeds.Kind.TELL, null, n.key(), Noun.EVENT + m.event(), 0, 0,
				World.NONE, 0, word == null ? null : word.id(), m.line(), Deeds.Seen.NAMED);
		return news == null ? Kernel.carry(c, "told: " + m.line(), told) : Kernel.carry(c, "told: " + m.line(), told,
				Follow.gives(c, news.holder().key(w), news.gp() * Money.GP, news.payer(), news.from(), "news"));
	}

	/**
	 * What the event is worth to the hearer before they are told it, as a want of theirs met by the
	 * telling; null if nothing.
	 */
	private static Wants.Want worth(Kernel.Call c, People.Who who, int event) {
		World w = c.w();
		int here = c.here();
		Holder holder = who.local() != null ? Holder.of(who.local()) : new Holder(null, who.person().id, here);
		Realm r = holder.realm(w);
		Knowledge k = Knowledge.of(c.tx(), c.cid(), here, r == null ? World.NONE : r.id, holder.key(w), false);
		Event e = w.log.events().get(event);
		if (k.has(event)) {
			return null;
		}
		int gp;
		if (e.circle() == Event.Circle.CLOSED) {
			boolean against = r != null && e.namedRealms().stream().anyMatch(x -> WorldView.enemies(w, r).contains(x)
					|| r.claims.keySet().stream().anyMatch(q -> w.provinces[q].owner == x));
			gp = against ? CLOSED_GP : 0;
		} else {
			boolean bears = Wants.of(k, here).stream().filter(x -> x.holder().equals(holder)).anyMatch(x -> {
				String tag = Leads.Id.parse(x.id()).tag();
				return e.namedProvinces().contains(x.where())
						|| tag.matches("[pr]\\d+") && (tag.startsWith("p") ? e.namedProvinces() : e.namedRealms())
								.contains(Integer.parseInt(tag.substring(1)));
			});
			Knowledge.Known road = k.known(event);
			long ahead = road == null ? MOST_OPEN
					: Math.ceilDiv(road.arrival() - k.minute(), (long) WorldStore.MINUTES_PER_DAY);
			gp = bears ? (int) Math.min(MOST_OPEN, ahead * GP_A_DAY) : 0;
		}
		Realm payer = r == null || Far.thin(r) ? null : r;
		gp = gp == 0 ? 0 : Math.max(1, (int) Math.round(gp * Nature.dealing(holder.temper(w))));
		return gp == 0 ? null
				: new Wants.Want(new Leads.Id(Wants.Kind.WORD, here, "tell-e" + event).toString(), Wants.Kind.WORD,
						Wants.End.TELL, holder, 1, e.toString(), "news", here, gp, payer,
						payer == null ? "the town of " + w.provinces[here].name : payer.name, "", List.of());
	}

	/**
	 * A lie (point 3): the one who hears it weighs it by the Influence rule, a Deception check
	 * against 15 or their Intelligence, with their attitude; believed, it is news of theirs.
	 */
	static Map<String, Object> lie(Kernel.Call c, Noun n, String what) {
		if (!(n instanceof Noun.Someone s)) {
			return Kernel.nothing("a lie is weighed by one who hears it: tell it to a person");
		}
		Holder holder = Dealing.holder(c.w(), s.who());
		Consent.Grounds g = Promising.grounds(c, holder);
		g.worsens().add("it is not so, and they have only the band's word for it");
		Promising.bearing(g, Nature.rules(holder.temper(c.w())), Trait.TRUSTING);
		String request = "believe " + what;
		Consent.Answer ans = Promising.urge(c, s.who(), n.key(), request, g, Consent.Lean.HESITANT.name(), DECEPTION);
		if (!ans.yes()) {
			return Promising.no(c, ans, n.key(), request, holder);
		}
		Map<String, Object> m = Kernel.carry(c, "said, and believed",
				c.deed(Deeds.Kind.TELL, n, Noun.LIE + what, 0, 0, World.NONE, 0, what));
		m.put("consent", ans.view(List.of()));
		return m;
	}

	/**
	 * promise peace (point 4): the head of one of a feud's two houses binds their house to peace,
	 * by the Influence rule; when both heads are bound, the feud has no cause left and ends.
	 */
	static Map<String, Object> peace(Kernel.Call c, People.Who who) {
		World w = c.w();
		Locals.Local head = who.local();
		Trouble feud = head == null || head.role() != Locals.Role.HEAD ? null
				: Troubles.of(w.provinces[head.province()]).stream().filter(t -> t.kind() == TroubleKind.FEUD)
						.findFirst().orElse(null);
		if (feud == null) {
			return Kernel
					.nothing(new Noun.Someone(who).name(w) + " heads no house in a feud: there is no peace to make");
		}
		Noun.Den d = new Noun.Den(head.province(), TroubleKind.FEUD);
		List<Locals.Local> heads = Locals.set(w, w.provinces[head.province()]).stream()
				.filter(l -> l.role() == Locals.Role.HEAD).toList();
		Holder holder = Holder.of(head);
		Consent.Grounds g = Promising.grounds(c, holder);
		g.worsens().add("peace with "
				+ heads.stream().filter(l -> !l.worldRef().equals(head.worldRef())).findFirst().orElseThrow().cause()
				+ ", which it is feuding with");
		Promising.bearing(g, Nature.rules(head.temper()), Trait.WRATHFUL);
		String key = head.worldRef(), request = Promises.Term.PEACE.word() + " " + d.key();
		Consent.Answer ans = Promising.urge(c, who, key, request, g, c.a().judged(), c.a().skill());
		if (!ans.yes()) {
			return Promising.no(c, ans, key, request, holder);
		}
		WorldStore.act(c.tx(), c.cid(),
				Deeds.of(c.tx(), c.cid(), w, Deeds.Kind.PROMISE, key, Things.BAND, d.key(), 0, 0, World.NONE, 0,
						Promises.Term.PEACE.word(), head.byname(w) + " promised the band peace.", Deeds.Seen.NAMED));
		boolean both = heads.stream().allMatch(
				h -> c.ledger().done.stream().map(Ledger.Done::deed).anyMatch(x -> h.worldRef().equals(x.doer())
						&& d.key().equals(x.what()) && Promises.Term.PEACE.word().equals(x.how())));
		Map<String, Object> m = both ? end(c, d) : Kernel.carry(c, "promised peace");
		m.put("consent", ans.view(List.of()));
		return m;
	}

	/** The band's swords: the engine party's active members, at least one. */
	static int swords(se.hirt.mcp.rpg.persistence.Tx tx, long cid) {
		return (int) Math.max(1,
				tx.count("SELECT COUNT(*) FROM party_membership WHERE campaign_id = ? AND state = 'ACTIVE'", cid));
	}
}
