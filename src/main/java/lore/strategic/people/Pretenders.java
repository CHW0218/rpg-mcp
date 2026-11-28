package lore.strategic.people;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Cause;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Rounding;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.people.Legitimacy.How;
import lore.strategic.shared.Armies;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Incomes;
import lore.strategic.shared.Names;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Reach;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Wars;

/** Pretenders, civil war and coup (stage 1 spec b.5 to b.8). */
public final class Pretenders {
	private Pretenders() {
	}

	/**
	 * A living exile of the realm (lowest id); else b.5: the adult cadet with the highest ambition
	 * (ties: eldest); else a restless marshal.
	 */
	public static Person candidate(World w, Realm r) {
		for (Person p : w.persons) {
			if (p.alive && p.exiledFrom == r.id) {
				return p;
			}
		}
		Person marshal = Succession.marshal(w, r);
		return Succession.cadets(w, r).stream()
				.max(Comparator.comparingInt((Person p) -> p.ambition).thenComparing(Succession.ELDEST.reversed()))
				.orElse(marshal != null && marshal.ambition >= PeopleTuning.RESTLESS_MARSHAL ? marshal : null);
	}

	/** The civil war the realm is in, as crown or as pretender, or null. */
	public static War civilWar(World w, Realm r) {
		return w.wars.stream().filter(war -> w.realm(war.attacker).pretenderOf == war.defender
				&& (war.attacker == r.id || war.defender == r.id)).findFirst().orElse(null);
	}

	/** b.5: in a civil war, or within 120 months after one or a coup ended. */
	public static boolean inCrisis(World w, Realm r) {
		return w.now() < r.crisisUntil || civilWar(w, r) != null;
	}

	/** Counts months by law; a pretender's realm whose crown fell to others is released. */
	public static void monthly(World w) {
		for (Realm r : w.landed()) {
			if (r.pretenderOf == World.NONE) {
				int law = Succession.law(w, r).ordinal();
				w.stats.lawMonths[law]++;
				w.stats.civilWarMonths[law] += civilWar(w, r) != null ? 1 : 0;
			} else if (civilWar(w, r) == null) {
				release(w, r);
			}
			if (Legitimacy.uneasy(r)) {
				roll(w, r, PeopleTuning.UNEASE_CHANCE, false);
			}
		}
		for (War war : new ArrayList<>(w.wars)) {
			Realm party = w.realm(war.attacker);
			if (party.pretenderOf == war.defender) {
				end(w, war, party, w.realm(war.defender));
			}
		}
	}

	/**
	 * One roll of b.6 by a realm not in crisis that has a candidate: a civil war, or a coup. The
	 * chance is multiplied by 1.5 at step 2 and 2 at step 1 (stage 1 spec c.3).
	 */
	public static void roll(World w, Realm r, double chance, boolean atDeath) {
		Person candidate = inCrisis(w, r) ? null : candidate(w, r);
		if (candidate == null) {
			return;
		}
		int hazard = atDeath ? 0 : 1;
		w.stats.rolls[hazard]++;
		if (!w.dice.chance(chance * PeopleTuning.PRETENDER_FACTOR[r.step])) {
			return;
		}
		w.stats.fired[hazard]++;
		if (Realms.owned(w, r.id).size() >= PeopleTuning.CIVIL_WAR_PROVINCES) {
			rise(w, r, candidate);
		} else {
			coup(w, r, candidate);
		}
	}

	/** The split of b.7 and the war; the pretender's side is a KINGDOM (design B section 1). */
	public static void rise(World w, Realm r, Person pretender) {
		Person ruler = w.person(r.ruler);
		boolean exile = returns(w, pretender);
		int edge = pretender.mil + pretender.dip - ruler.mil - ruler.dip;
		double share = Math.clamp(
				PeopleTuning.SHARE_BASE + PeopleTuning.SHARE_PER_WEIGHT * edge
						- PeopleTuning.SHARE_PER_LEGITIMACY * (r.legitimacy - PeopleTuning.SHARE_EVEN_LEGITIMACY),
				PeopleTuning.SHARE_MIN, PeopleTuning.SHARE_MAX);
		int[] dist = Reach.distances(w, r);
		List<Province> order = Realms.owned(w, r.id);
		order.removeIf(p -> p.id == r.capital);
		order.sort(Comparator.comparingInt((Province p) -> -dist[p.id]).thenComparingInt(p -> p.id));
		double limit = share * Realms.totalProsperity(w, r.id);
		List<Province> taken = new ArrayList<>();
		int prosperity = 0;
		for (Province p : order) {
			if (!taken.isEmpty() && prosperity + p.prosperity > limit) {
				break;
			}
			taken.add(p);
			prosperity += p.prosperity;
		}
		boolean kin = r.kin.remove((Integer) pretender.id);
		r.generals.remove((Integer) pretender.id);
		Realm party = w.newRealm(RealmKind.KINGDOM, r.people);
		party.name = "the party of " + pretender.name;
		party.pretenderOf = r.id;
		party.step = WorldTuning.NEW_REALM_STEP;
		for (Province p : taken) {
			Changes.owner(w, p, party.id);
			p.cores.add(party.id);
		}
		party.capital = World.NONE;
		Realms.fixCapital(w, party);
		// The same share of every stock goes over: men under arms, men in reserve, coin.
		Armies.unlead(w, pretender.id);
		Incomes.assess(w, party);
		Incomes.assess(w, r);
		party.manpower = Math.min((int) (share * r.manpower), party.maxManpower);
		r.manpower = Math.min(r.manpower - party.manpower, r.maxManpower);
		party.treasury = (int) (share * Math.max(r.treasury, 0));
		r.treasury -= party.treasury;
		int men = 0;
		for (Army a : w.armiesOf(r.id)) {
			int part = Rounding.round250(share * a.size);
			Armies.resize(w, a, a.size - part);
			men += part;
		}
		if (men >= WorldTuning.MIN_ARMY) {
			Changes.raiseArmy(w, party.id, men, party.capital, World.NONE);
		}
		claim(w, pretender);
		party.house = pretender.house;
		Persons.crown(w, party, pretender);
		party.reignStart = w.now();
		Legitimacy.atAccession(w, party, How.FIRST);
		w.newWar(party.id, r.id, Cause.THRONE, List.of());
		w.stats.pretenders++;
		w.log(new Event.PretenderRose(w.now(), pretender.id, ruler.id, r.id, taken.size(), kin, exile));
	}

	/** The endings of b.7, first that applies. */
	private static void end(World w, War war, Realm party, Realm crown) {
		double held = held(w, party, crown);
		Person pretender = w.person(party.ruler);
		if (w.provinces[crown.capital].controller == party.id || held >= PeopleTuning.PRETENDER_WINS_SHARE) {
			Person old = w.person(crown.ruler);
			crown.treasury += party.treasury;
			for (Army a : w.armiesOf(party.id)) {
				a.realm = crown.id;
				a.leader = World.NONE;
			}
			absorb(w, party, crown);
			Incomes.assess(w, crown);
			crown.manpower = Math.min(crown.maxManpower, crown.manpower + party.manpower);
			boolean killed = fate(w, old, PeopleTuning.USURPED_DEATH, crown.id);
			Succession.seat(w, crown, pretender, pretender.house == crown.house ? How.USURPER_KIN : How.USURPER);
			w.stats.usurpations++;
			w.log(new Event.Usurped(w.now(), pretender.id, crown.id, old.id, killed));
		} else if (held == 0) {
			absorb(w, party, crown);
			fate(w, pretender, PeopleTuning.FALLEN_PRETENDER_DEATH, crown.id);
			crown.legitimacy = Math.min(PeopleTuning.LEGITIMACY_MAX,
					crown.legitimacy + PeopleTuning.VICTORY_LEGITIMACY);
			w.stats.pretendersFell++;
			w.log(new Event.PretenderFell(w.now(), crown.ruler, crown.id, pretender.id));
		} else if (w.now() - war.start >= PeopleTuning.PARTITION_MONTHS) {
			Wars.end(w, war);
			release(w, party);
			Wars.truce(w, party.id, crown.id, PeopleTuning.PARTITION_TRUCE_MONTHS);
			List<Integer> kept = Realms.owned(w, party.id).stream().map(p -> p.id).toList();
			w.stats.partitions++;
			w.log(new Event.Partition(w.now(), crown.id, pretender.id, kept, party.id));
		} else {
			return;
		}
		crown.crisisUntil = w.now() + PeopleTuning.CRISIS_MONTHS;
		party.crisisUntil = crown.crisisUntil;
	}

	/** The share of the two sides' prosperity in provinces the pretender's side controls. */
	private static double held(World w, Realm party, Realm crown) {
		int controlled = 0;
		int total = 0;
		for (Province p : w.provinces) {
			if (p.owner == party.id || p.owner == crown.id) {
				total += p.prosperity;
				controlled += p.controller == party.id ? p.prosperity : 0;
			}
		}
		return total == 0 ? 0 : (double) controlled / total;
	}

	/** b.8. */
	private static void coup(World w, Realm r, Person candidate) {
		returns(w, candidate);
		boolean seized = w.dice.chance(PeopleTuning.COUP_SUCCESS);
		if (seized) {
			boolean kin = r.kin.contains(candidate.id);
			fate(w, w.person(r.ruler), PeopleTuning.COUP_RULER_DEATH, r.id);
			claim(w, candidate);
			Succession.seat(w, r, candidate, kin ? How.USURPER_KIN : How.USURPER);
		} else {
			r.kin.remove((Integer) candidate.id);
			Changes.kill(w, r, candidate);
		}
		r.crisisUntil = w.now() + PeopleTuning.CRISIS_MONTHS;
		w.stats.coups++;
		w.log(new Event.Coup(w.now(), candidate.id, r.id, seized));
	}

	/** The party's provinces pass back to the crown, and the party ends. */
	private static void absorb(World w, Realm party, Realm crown) {
		for (Province p : Realms.owned(w, party.id)) {
			Changes.owner(w, p, crown.id);
		}
		Changes.endRealm(w, party);
	}

	private static void claim(World w, Person p) {
		if (p.house == World.NONE) {
			Persons.foundHouse(w, p);
		}
	}

	private static void release(World w, Realm party) {
		party.pretenderOf = World.NONE;
		party.crown(Names.landed(RealmKind.KINGDOM, w.provinces[party.capital].name), w.now());
	}

	/** An exile who rises or tries a coup is home again (design D rule 6). */
	private static boolean returns(World w, Person p) {
		boolean exile = p.exiledFrom != World.NONE;
		p.exiledFrom = World.NONE;
		w.stats.exilesReturned += exile ? 1 : 0;
		return exile;
	}

	/** Dies with the chance, otherwise goes into exile. */
	private static boolean fate(World w, Person p, double chance, int from) {
		boolean killed = w.dice.chance(chance);
		if (killed) {
			p.alive = false;
			w.stats.rulerDeaths++;
		} else {
			p.exiledFrom = from;
		}
		return killed;
	}
}
