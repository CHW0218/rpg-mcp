package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Tx;

/**
 * propose: terms asked of a holder, judged by a sum of reasons (code design wants, section 4), each
 * a small whole number with its words; yes above zero; a no names the one change that would have
 * turned it. A nature's rule moves only a reason that is there.
 */
final class Bargain {
	static final int MAX_SHARE = 50, QUARTER = 25, PERCENT = 100, TENTHS = 10, ROOM = 4, WEEKS_A_STEP = 4,
			REGARD_STEP = 10, MOST_REGARD = 3, STRANGER_BELOW = 5, STRANGER = -3, THIN = -2, AGAIN = 2,
			NOT_FORGIVEN = 5, HEARD = 2, DAYS_A_WEEK = 7;
	/** What agreeing to service or leave says until the world acts on it. */
	static final String YOURS = "the world does not yet act on this: it is yours to honour";

	enum Term {
		ADVANCE, RATE, RETAINER, SERVICE, LEAVE
	}

	record Reason(int value, String words) {
		String said() {
			return (value > 0 ? "+" : "") + value + " " + words;
		}
	}

	/**
	 * What is asked and of whom: the want or null, the holder's rules and realm, what bears on it.
	 */
	private record Ask(Term term, Wants.Want want, List<String> rules, Realm realm, boolean known, boolean thin) {
		boolean has(Trait t) {
			return rules.contains(Nature.rule(t));
		}

		int offered() {
			return want == null ? 0 : want.gp();
		}

		/**
		 * The reasons for a term of {@code figure}, at {@code regard}, with a check won or lost.
		 */
		List<Reason> reasons(int figure, int regard, String check) {
			List<Reason> out = new ArrayList<>();
			if (want != null) {
				out.add(new Reason(want.weight(), "needs it"));
			}
			int cost = switch (term) {
			case ADVANCE -> Math.max(0, Math.ceilDiv(figure, QUARTER) - (has(Trait.TRUSTING) ? 1 : 0));
			case RATE -> Math.ceilDiv((figure - offered()) * TENTHS, offered()) * (has(Trait.GRASPING) ? 2 : 1);
			case RETAINER -> Math.ceilDiv(figure, WEEKS_A_STEP);
			case SERVICE, LEAVE -> 0;
			};
			if (cost > 0) {
				out.add(new Reason(-cost, terms(figure) + switch (term) {
				case ADVANCE ->
					" before the work is done" + (has(Trait.TRUSTING) ? ": " + Nature.rule(Trait.TRUSTING) : "");
				case RATE -> has(Trait.GRASPING) ? ": " + Nature.rule(Trait.GRASPING) : "";
				default -> ", needed or not";
				}));
			}
			if (realm != null) {
				int r = Math.clamp(regard / REGARD_STEP, -MOST_REGARD, MOST_REGARD);
				out.add(has(Trait.SUSPICIOUS) && regard < STRANGER_BELOW
						? new Reason(STRANGER, Nature.rule(Trait.SUSPICIOUS))
						: new Reason(r, r > 0 ? "thinks well of the band"
								: r < 0 ? "thinks ill of the band" : "does not know the band"));
			}
			if (known) {
				out.add(new Reason(1, "knows the band for such work"));
			}
			if (thin) {
				out.add(new Reason(THIN, "the treasury of " + realm.name + " is thin"));
			}
			if (check != null) {
				boolean won = check.equalsIgnoreCase("won");
				out.add(new Reason(won ? 1 : -1, won ? "was won over in argument" : "was not won over"));
			}
			return out;
		}

		int sum(int figure, int regard, String check) {
			return reasons(figure, regard, check).stream().mapToInt(Reason::value).sum();
		}

		/** The term in words. */
		String terms(int figure) {
			return switch (term) {
			case ADVANCE -> "an advance of " + figure * offered() / PERCENT + " gp";
			case RATE -> figure + " gp in place of " + offered();
			case RETAINER -> "a wage for " + figure + " weeks";
			case SERVICE -> "service in the war";
			case LEAVE -> "leave to pass through " + realm.name + " this season";
			};
		}
	}

	private Bargain() {
	}

	/** Distinct pieces of work of the kind the band is known by name for where {@code k} stands. */
	static long known(Knowledge k, Wants.Kind kind) {
		// A trouble or lair counts by its deed; wages and word, which no deed resolves, by their claim.
		return k.ledger().done.stream()
				.filter(d -> d.deed().want() != null && d.event() != World.NONE && d.deed().seen() == Deeds.Seen.NAMED
						&& d.deed().kind() != Deeds.Kind.BROUGHT && Leads.Id.parse(d.deed().want()).kind() == kind
						&& k.has(d.event()) && d.deed().kind() != Deeds.Kind.PAY
						&& (d.deed().kind() != Deeds.Kind.CLAIM || Leads.Id.parse(d.deed().want()).end().daily()
								|| Leads.Id.parse(d.deed().want()).end() == Wants.End.TELL))
				.map(d -> d.deed().want()).distinct().count();
	}

	/** What was paid on a want so far: advances and claims. */
	static int paid(List<Deeds.Deed> deeds, String want) {
		return deeds.stream().filter(d -> d.kind() == Deeds.Kind.CLAIM && want.equals(d.want()))
				.mapToInt(d -> Math.abs(d.amount())).sum();
	}

	/** The figure of the last such term agreed on the want, else {@code offered}. */
	static int agreed(List<Deeds.Deed> deeds, String want, Term term, int offered) {
		return deeds.stream()
				.filter(d -> d.kind() == Deeds.Kind.AGREED && want.equals(d.want())
						&& term.name().equalsIgnoreCase(d.reason()))
				.reduce((a, b) -> b).map(Deeds.Deed::amount).orElse(offered);
	}

	static Map<String, Object> propose(Tx tx, long cid, World w, int here, Bridge.Act a) {
		Term term = Arrays.stream(Term.values()).filter(t -> t.name().equalsIgnoreCase(a.terms())).findFirst()
				.orElseThrow(() -> Refs.refused("terms", "advance, rate, retainer, service, leave or hire", a.terms(),
						Arrays.stream(Term.values()).map(t -> t.name().toLowerCase()).toList()));
		People.Who who = People.who(tx, cid, w, "to", a.to(), null, null);
		Deeds.check(who.place(w) == here && (who.person() != null || who.local().role() != Locals.Role.SELLSWORD), "to",
				(who.place(w) == here ? "A hand is hired: terms hire. " : "Propose to someone where the band is. ")
						+ here(w, here));
		Wants.Holder holder = who.local() != null ? Wants.Holder.of(who.local())
				: new Wants.Holder(null, who.person().id, here);
		Knowledge k = Knowledge.party(tx, cid);
		Wants.Want want = a.lead() == null ? null : Wants.find(k, a.lead());
		Deeds.check(a.lead() == null || want != null && want.holder().equals(holder), "lead",
				want == null ? "No such want where the band is: see the holder's wants or world:VIEW leads."
						: "That is for " + want.holder().words(w) + " to give.");
		int figure = figure(term, want, a);
		Realm realm = holder.realm(w);
		List<Deeds.Deed> deeds = Deeds.rows(tx, cid);
		Deeds.check(term != Term.ADVANCE || Work.bind(tx, cid, null, want.id()) != null && paid(deeds, want.id()) == 0,
				"lead", "An advance is paid once, on work the band has taken: world:ACT take first.");
		Deeds.check(term != Term.LEAVE || realm != null, "to", "Leave is asked of someone of a realm.");
		Knowledge at = new Knowledge(w, k.ledger(), k.days(), here, k.minute(), World.NONE, null, false);
		Ask ask = new Ask(term, want, Nature.rules(holder.temper(w)), realm, want != null && known(at, want.kind()) > 0,
				realm != null && Far.thin(realm));
		String key = want != null ? want.id()
				: who.local() != null ? who.local().worldRef() : "person:" + who.person().id;
		Deeds.Deed probe = Deeds.made(tx, cid, w, Deeds.Kind.ASKED, here, figure, realm == null ? World.NONE : realm.id,
				0, term.name().toLowerCase(), null).on(key);
		long before = deeds.stream().filter(d -> (d.kind() == Deeds.Kind.ASKED || d.kind() == Deeds.Kind.AGREED)
				&& key.equals(d.want()) && d.month() == probe.month() && d.day() == probe.day()).count();
		var m = new LinkedHashMap<String, Object>();
		m.put("to", holder.words(w));
		m.put("lead", want == null ? null : want.id());
		m.put("terms", ask.terms(figure));
		if (before >= HEARD || term == Term.RATE && ask.has(Trait.PROUD)) {
			m.put("answer", "no");
			m.put("reasons", List.of(before >= HEARD ? "will not hear a third asking today"
					: Nature.rule(Trait.PROUD) + ": the sum offered is the sum"));
			m.put("turn", before >= HEARD ? "asking another day" : "asking other terms than a higher sum");
			m.values().removeIf(v -> v == null);
			return m;
		}
		int regard = realm == null ? 0 : Knowledge.regard(Knowledge.learned(tx, cid)).getOrDefault(realm.id, 0);
		int sum = ask.sum(figure, regard, a.check());
		int cost = before == 0 || realm == null ? 0 : ask.has(Trait.WRATHFUL) ? NOT_FORGIVEN : AGAIN;
		m.put("answer", sum > 0 ? "yes" : "no");
		m.put("reasons", ask.reasons(figure, regard, a.check()).stream().map(Reason::said).toList());
		m.put("sum", sum);
		m.put("turn", sum > 0 ? null : turn(ask, figure, regard, a.check()));
		Deeds.Deed d = new Deeds.Deed(sum > 0 ? Deeds.Kind.AGREED : Deeds.Kind.ASKED, probe.month(), probe.day(), here,
				figure, probe.realm(), -cost, probe.reason(), null, probe.who(), probe.seen(), key);
		WorldStore.act(tx, cid, d);
		m.put("standing", cost == 0 ? null : realm.name + ": -" + cost + " for asking again");
		// A preview's cost carries what asking again costs (code design people, fault 4).
		m.put("cost", cost == 0 ? null : Map.of("standing", Map.of(realm.name, -cost)));
		m.put("note", sum > 0 && (term == Term.SERVICE || term == Term.LEAVE) ? YOURS : null);
		if (sum > 0 && term == Term.ADVANCE) {
			int gp = figure * want.gp() / PERCENT;
			Realm payer = want.payer();
			String from = payer == null ? want.from() : payer.name;
			WorldStore.act(tx, cid, Deeds.made(tx, cid, w, Deeds.Kind.CLAIM, here, payer == null ? gp : -gp,
					payer == null ? World.NONE : payer.id, 0, from + ", in advance", null).on(key));
			Work.credit(tx, cid, gp, from);
			m.put("paid", Map.of("gp", gp, "from", from));
		}
		m.values().removeIf(v -> v == null);
		return m;
	}

	/** Who can be dealt with where the band is, and how (code design people, fault 7). */
	static String here(World w, int here) {
		List<Locals.Local> set = Locals.set(w, w.provinces[here]);
		return "Here: "
				+ String.join(", ",
						set.stream().filter(l -> l.role() != Locals.Role.SELLSWORD)
								.map(l -> l.byname(w) + ", " + l.office(w)).toList())
				+ String.join("",
						w.persons.stream().filter(p -> p.alive && People.where(w, p) == here)
								.map(p -> ", " + p.name + ", " + People.office(w, p)).toList())
				+ ": propose {to, terms}; a find is sold to the office that buys it. Hands for hire: "
				+ String.join(", ",
						set.stream().filter(l -> l.role() == Locals.Role.SELLSWORD).map(Locals.Local::name).toList())
				+ ": propose {to, terms: hire, days} or hire {person, days}.";
	}

	/** The term's figure: the share of an advance, the sum of a rate, the weeks of a retainer. */
	private static int figure(Term term, Wants.Want want, Bridge.Act a) {
		Deeds.check(term == Term.SERVICE || term == Term.LEAVE || want != null && want.gp() > 0, "lead",
				"An advance, a rate or a retainer is asked on a want that pays: name it by its id.");
		return switch (term) {
		case ADVANCE -> {
			Deeds.check(want.end() == Wants.End.SETTLE || want.end() == Wants.End.CLEAR, "terms",
					"An advance is paid on a trouble or a lair; a wage is paid by the day: ask for a retainer.");
			Deeds.check(a.share() != null && a.share() > 0 && a.share() <= MAX_SHARE, "share",
					"share is the part paid now, in hundredths: 1 to " + MAX_SHARE + ".");
			yield a.share();
		}
		case RATE -> {
			Deeds.check(a.coin() != null && a.coin() > want.gp() && a.coin() <= want.gp() + want.gp() / ROOM, "coin",
					"coin is the sum asked: more than " + want.gp() + " gp and at most a quarter more.");
			yield a.coin();
		}
		case RETAINER -> {
			Deeds.check(want.end() == Wants.End.WALL || want.end() == Wants.End.WATCH, "terms",
					"A retainer is a standing wage for a wall or a watch.");
			Deeds.check(a.weeks() != null && a.weeks() > 0, "weeks", "weeks must be 1 or more.");
			yield a.weeks();
		}
		case SERVICE, LEAVE -> 0;
		};
	}

	/** The one change that would turn a no: a smaller term, a won argument, or better regard. */
	private static String turn(Ask ask, int figure, int regard, String check) {
		int least = ask.term == Term.RATE ? ask.offered() + 1 : 1;
		int step = ask.term == Term.ADVANCE ? QUARTER : 1;
		for (int f = (Math.ceilDiv(figure, step) - 1) * step; f >= least && ask.term != Term.SERVICE
				&& ask.term != Term.LEAVE; f -= step) {
			if (ask.sum(f, regard, check) > 0) {
				return ask.terms(f) + " instead";
			}
		}
		if (ask.term == Term.ADVANCE && ask.sum(0, regard, check) > 0) {
			return "asking no advance";
		}
		if (check == null && ask.sum(figure, regard, "won") > 0) {
			return "winning them over in argument (a persuasion check)";
		}
		for (int r = regard + 1; ask.realm != null && r <= MOST_REGARD * REGARD_STEP; r++) {
			if (ask.sum(figure, r, check) > 0) {
				return "the band standing at " + r + " or better with " + ask.realm.name;
			}
		}
		return "nothing they would take today";
	}
}
