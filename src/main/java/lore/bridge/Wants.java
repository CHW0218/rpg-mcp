package lore.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import lore.ground.Ground;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Season;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Trait;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.shared.CompanyRoster;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Relations;
import lore.strategic.troubles.Troubles;
import lore.strategic.war.WarEffort;

/**
 * What the actors of the world want (code design wants, sections 1 and 2): one table of rows,
 * computed for one town from the state and what has reached it, the same on every call, touching no
 * dice. Work, talk, approach and bargain read it.
 */
final class Wants {
	static final int GP_PER_WEIGHT = 40, CLAIM_GP_PER_WEIGHT = 30, SWORD_GP = 2, QUIET_ROAD_GP = 1, WORD_GP = 1,
			STANDING_GP = 40;
	static final int MAX_WEIGHT = 5, UNREST = 30, RISING = 50, PROSPEROUS = 5, OTHERS_DAYS = 6, PURSE_SHARE = 3,
			TOWN_SHARE = 2, MOST_KNOWN = 5, ASKS = 3;
	static final double KNOWN_STEP = 0.1;

	/** A want's kind; DELVE is a site's lead, which no one asks for (section 2). */
	enum Kind {
		SAFETY, ORDER, ARMS, GAIN, WORD, STANDING, DELVE
	}

	/** The deed that ends a want; the first seven are work a band takes. */
	enum End {
		SETTLE, CLEAR, WATCH, WALL, ESCORT, TELL, DELVE, SERVICE, SIEGE, STIR, BRING, BARGAIN, HIRE, NOTHING, CLAIM;

		boolean taken() {
			return ordinal() <= DELVE.ordinal();
		}

		boolean daily() {
			return this == WATCH || this == WALL || this == ESCORT || this == SERVICE;
		}

		/** Something a band of sellswords can do: a lead. */
		boolean lead() {
			return ordinal() < BARGAIN.ordinal();
		}
	}

	/**
	 * An office of a town, a hand for hire by its number in {@code person}, or a person of the
	 * world. A merchant or a hand deals on their own account, not their town's owner's.
	 */
	record Holder(Locals.Role role, int person, int province) {
		static Holder of(Locals.Local l) {
			return new Holder(l.role(), l.role() == Locals.Role.SELLSWORD ? l.index() : World.NONE, l.province());
		}

		String words(World w) {
			return role != null ? local(w).byname(w) + ", " + local(w).office(w)
					: w.person(person).name + ", " + People.office(w, w.person(person));
		}

		Realm realm(World w) {
			return role == null ? People.serving(w, w.person(person))
					: role.ordinal() < Locals.Role.MERCHANT.ordinal() ? w.realm(w.provinces[province].owner) : null;
		}

		Set<Trait> temper(World w) {
			return role != null ? local(w).temper() : w.person(person).temper;
		}

		private Locals.Local local(World w) {
			return role == Locals.Role.SELLSWORD ? Locals.hands(w, w.provinces[province]).get(person - 1)
					: Locals.of(w, province, role.name());
		}
	}

	/**
	 * One want (section 1): {@code where} it is done; {@code gp} what it gives (by the day, a
	 * sword, if its end is), from {@code payer}'s treasury or, with none, from {@code from}.
	 */
	record Want(String id, Kind kind, End end, Holder holder, int weight, String about, String cause, int where, int gp,
			Realm payer, String from, String ifUnmet, List<String> others) {
		Map<String, Object> view(World w, int swords) {
			var m = new LinkedHashMap<String, Object>();
			m.put("id", id);
			m.put("holder", holder.words(w));
			m.put("kind", kind.name().toLowerCase());
			m.put("about", about);
			m.put("weight", weight);
			m.put("cause", cause);
			m.put("ends_by",
					end == End.BARGAIN ? "propose service or leave to " + holder.words(w) + ", naming this lead"
							: end.name().toLowerCase());
			m.put("pay", gp == 0 ? null : gp);
			m.put("paid", gp == 0 ? null : end.daily()
					? gp + " gp a sword a day: " + gp * swords + " gp a day for the band of " + swords : "on report");
			m.put("from", gp == 0 ? null : from);
			m.put("if_unmet", ifUnmet);
			m.put("others", others.isEmpty() ? null : others);
			m.values().removeIf(v -> v == null);
			return m;
		}
	}

	private interface Row {
		void add(At at);
	}

	/** The twelve rules of section 2, each for the town {@code at}. */
	private static final List<Row> ROWS = List.of(
			at -> Troubles.of(at.p)
					.forEach(t -> at.want(t.kind() == TroubleKind.FEUD ? Kind.ORDER : Kind.SAFETY, End.SETTLE,
							at.reeve(), t.kind().name(), t.severity() + 1, at.p.name, Places.began(at.w, at.p, t),
							at.p.id, 0, "it does its harm each month until it fades or others end it")),
			at -> Stream.concat(Stream.of(at.p.id), Arrays.stream(at.p.neighbors).boxed()).sorted()
					.map(n -> at.w.provinces[n]).filter(l -> l.lair() != null).forEach(l -> {
						int weight = Math.min(MAX_WEIGHT, l.lair().tier());
						at.want(Kind.SAFETY, End.CLEAR, at.reeve(), "p" + l.id, weight, l.name, Places.lair(l), l.id, 0,
								"its beasts raid " + at.p.name);
					}),
			at -> {
				boolean rebels = at.w.realm(at.p.controller) != null
						&& at.w.realm(at.p.controller).kind == RealmKind.REBELS;
				if (rebels || at.p.unrest >= UNREST) {
					at.want(Kind.ORDER, End.WATCH, at.reeve(), null, rebels ? 4 : at.p.unrest >= RISING ? 3 : 2,
							at.p.name, rebels ? "Rebels hold " + at.p.name + "." : at.p.name + " is restless.", at.p.id,
							0, "a rising");
				}
			}, at -> {
				int enemy = at.capital() ? WarEffort.outmatchedBy(at.w, at.owner) : World.NONE;
				if (enemy != World.NONE) {
					String against = at.w.realm(enemy).name;
					at.want(Kind.ARMS, End.SERVICE, at.ruler(), "r" + enemy, at.besieged().isEmpty() ? 3 : 4, against,
							at.owner.name + " is outmatched in its war with " + against + ".", at.p.id, 0,
							"the war takes its course");
				}
			}, at -> {
				if (at.p.fort > 0 && at.owner != null
						&& Ground.bands(at.w, at.p.id).stream().noneMatch(b -> b.realm() == at.p.owner)) {
					at.want(Kind.ARMS, End.WALL, at.captain(), null, Relations.inWar(at.w, at.owner.id) ? 3 : 2,
							at.p.name, "The fort of " + at.p.name + " has no garrison.", at.p.id, 0,
							at.p.name + " is easier taken");
				}
			}, at -> {
				if (at.p.siege != null && at.owner != null && at.p.fort > 0) {
					at.want(Kind.SAFETY, End.SIEGE, at.captain(), null, 4, at.p.name, Places.siege(at.w, at.p), at.p.id,
							0, at.p.name + " falls");
				}
				at.besieged().forEach(q -> at.want(Kind.SAFETY, End.SIEGE, at.ruler(), "p" + q.id, 4, q.name,
						Places.siege(at.w, q), q.id, 0, q.name + " falls"));
			}, at -> {
				for (int n : at.p.neighbors) {
					Province to = at.w.provinces[n];
					boolean danger = Stream.of(at.p, to).flatMap(p -> Troubles.of(p).stream())
							.anyMatch(t -> t.kind() != TroubleKind.FEUD);
					boolean winter = at.w.season() == Season.WINTER;
					if (!to.wild() && Math.min(at.p.prosperity, to.prosperity) >= PROSPEROUS && at.owner != null) {
						at.want(Kind.GAIN, End.ESCORT, new Holder(Locals.Role.MERCHANT, World.NONE, at.p.id), "p" + n,
								danger || winter ? 2 : 1, to.name, "Merchants of " + at.p.name + " send goods to "
										+ to.name + (winter ? "; the winter roads are hard." : "."),
								n, 0, "the trade is lost");
					}
				}
			}, at -> {
				Realm r = at.owner;
				if (r != null && !at.capital() && r.capital != World.NONE) {
					Knowledge court = new Knowledge(at.w, at.k.ledger(), at.k.days(), r.capital, at.k.minute(),
							World.NONE, null, false);
					Troubles.of(at.p).stream().mapToInt(t -> Places.event(at.w, at.p, t))
							.filter(e -> e != World.NONE && !court.has(e))
							.forEach(e -> at.want(Kind.WORD, End.TELL, at.reeve(), "e" + e, 2,
									at.w.provinces[r.capital].name, Dates.line(at.w, at.w.log.events().get(e)),
									r.capital, Seasons.roads(at.w, at.k.days())[at.p.id][r.capital],
									"it reaches the court by the road in its time, or never"));
				}
			}, at -> {
				if (at.capital()) {
					at.owner.claims.keySet().stream().map(q -> at.w.provinces[q]).filter(q -> q.owner != at.owner.id)
							.forEach(q -> at.want(Kind.GAIN, End.STIR, at.ruler(), "p" + q.id,
									q.unrest >= UNREST ? 3 : 2, q.name, at.owner.name + " claims " + q.name + ".", q.id,
									0, "he presses it when he can"));
				}
			}, at -> {
				if (at.capital() && (Realms.wasUneasy(at.owner) || at.owner.regency)) {
					at.want(Kind.STANDING, End.BARGAIN, at.ruler(), null, 3, at.owner.name,
							"The throne of " + at.owner.name + " is "
									+ WorldView.Scale.LEGITIMACY.word(at.owner.legitimacy)
									+ (at.owner.regency ? ", and a regent rules" : "") + ".",
							at.p.id, 0, "pretenders");
				}
			},
			at -> Relics.sought(at.w, at.k.ledger()).stream()
					.filter(f -> People.where(at.w, at.w.person(f.claimant())) == at.p.id)
					.forEach(f -> at.want(Kind.STANDING, End.BRING, new Holder(null, f.claimant(), at.p.id), f.id(), 2,
							f.what(), f.lies(), at.p.id, f.owed(), "it stays where it is")),
			at -> at.w.living(RealmKind.COMPANY).stream()
					.filter(c -> c.company.state == CompanyState.IDLE && CompanyRoster.army(at.w, c) != null
							&& CompanyRoster.army(at.w, c).province == at.p.id)
					.forEach(c -> at.want(Kind.GAIN, End.NOTHING, new Holder(null, c.ruler, at.p.id), "r" + c.id, 2,
							c.name, c.name + " has no contract.", at.p.id, 0, "he takes the work himself")));

	private Wants() {
	}

	/** The wants held in a town, in the order of the rows. */
	static List<Want> of(Knowledge k, int town) {
		Province p = k.w().provinces[town];
		At at = new At(k.w(), k, p, k.w().realm(p.owner), new ArrayList<>());
		if (!p.wild()) {
			ROWS.forEach(r -> r.add(at));
			at.out.addAll(Hands.wants(k.w(), p));
		}
		return at.out;
	}

	/** The town's want with that id, or null. */
	static Want find(Knowledge k, String id) {
		return of(k, Leads.Id.parse(id).province()).stream().filter(x -> x.id.equals(id)).findFirst().orElse(null);
	}

	/** A town and the wants found in it. */
	private record At(World w, Knowledge k, Province p, Realm owner, List<Want> out) {
		Holder reeve() {
			return new Holder(Locals.Role.REEVE, World.NONE, p.id);
		}

		Holder captain() {
			return new Holder(Locals.Role.CAPTAIN, World.NONE, p.id);
		}

		Holder ruler() {
			return new Holder(null, owner.ruler, p.id);
		}

		boolean capital() {
			return owner != null && owner.capital == p.id && owner.kind.landed();
		}

		List<Province> besieged() {
			return capital() ? Arrays.stream(w.provinces).filter(q -> q.owner == owner.id && q.siege != null).toList()
					: List.of();
		}

		/**
		 * The want with what it gives (section 2): a base by kind and weight, {@code n} the days of
		 * road or what a find's owner gives; from the holder's purse (a third of the treasury at
		 * most; half from the town where it is thin; merchants their own); then the holder's
		 * nature; then what the band is known for here.
		 */
		void want(
			Kind kind, End end, Holder holder, String tag, int weight, String about, String cause, int where, int n,
			String ifUnmet) {
			int base = end == End.NOTHING ? 0
					: end.daily() ? kind == Kind.GAIN && weight == 1 ? QUIET_ROAD_GP : SWORD_GP : switch (kind) {
					case SAFETY, ORDER -> GP_PER_WEIGHT * weight;
					case GAIN -> CLAIM_GP_PER_WEIGHT * weight;
					case WORD -> WORD_GP * n;
					case STANDING -> end == End.BRING ? n : STANDING_GP;
					case ARMS, DELVE -> 0;
					};
			Realm payer = holder.realm(w);
			String from = holder.role() == Locals.Role.MERCHANT ? holder.words(w) : null;
			int gp = base;
			if (from == null && (payer == null || Far.thin(payer))) {
				gp /= TOWN_SHARE;
				payer = null;
				from = "the town of " + p.name;
			} else if (from == null) {
				gp = Math.min(gp, payer.treasury / PURSE_SHARE);
				from = payer.name;
			}
			double x = Nature.dealing(holder.temper(w));
			Knowledge here = new Knowledge(w, k.ledger(), k.days(), p.id, k.minute(), World.NONE, null, false);
			x *= 1 + KNOWN_STEP * Math.min(MOST_KNOWN, Bargain.known(here, kind));
			int[][] roads = Seasons.roads(w, k.days());
			List<String> others = end != End.SETTLE && end != End.CLEAR ? List.of() : w.living(RealmKind.COMPANY)
					.stream()
					.filter(c -> c.company.state == CompanyState.IDLE && CompanyRoster.army(w, c) != null
							&& roads[CompanyRoster.army(w, c).province][where] <= OTHERS_DAYS)
					.map(c -> c.name + ", idle " + roads[CompanyRoster.army(w, c).province][where] + " days away")
					.toList();
			String id = new Leads.Id(kind, p.id,
					end.name().toLowerCase() + (tag == null ? "" : "-" + tag.toLowerCase())).toString();
			out.add(new Want(id, kind, end, holder, weight, about, cause, where,
					base == 0 ? 0 : Math.max(1, (int) Math.round(gp * x)), payer, from, ifUnmet, others));
		}
	}
}
