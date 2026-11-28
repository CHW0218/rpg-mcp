package lore.strategic.war;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Event;
import lore.strategic.model.ModKind;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.shared.Borders;
import lore.strategic.shared.Incomes;
import lore.strategic.shared.Opinions;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Relations;
import lore.strategic.shared.Wars;

/**
 * Act 3 (spec 7.2 as revised by 16 and 17.7, 17.8): declaring war, calling allies, and coalitions.
 */
public final class WarDeclaration {
	private WarDeclaration() {
	}

	/**
	 * If the realm is fit for war and has any valid (target, cause) pair, it declares with chance
	 * 0.005 x (1 + mil/3), x 1.7 if every pair's target has a new ruler (stage 1 spec b.6), and
	 * picks the pair at random by weight.
	 */
	static boolean attempt(World w, Realm r) {
		List<WarTarget> options = fit(w, r) ? CasusBelli.options(w, r) : List.of();
		boolean allFresh = options.stream().allMatch(o -> fresh(w, o));
		double factor = allFresh ? WarTuning.OPPORTUNITY_FACTOR : 1;
		if (options.isEmpty() || !w.dice.chance(chance(w, r) * factor)) {
			return false;
		}
		declare(w, r, pick(w, options));
		return true;
	}

	/**
	 * The requirements to declare: past the opening peace, not in regency, step at least 2,
	 * exhaustion below 3, treasury at least 3 x upkeep, not already in a war, and no horde to face.
	 */
	static boolean fit(World w, Realm r) {
		return w.month >= WarTuning.OPENING_PEACE_MONTHS && !r.regency && r.step >= WarTuning.WAR_MIN_STEP
				&& r.exhaustion < WarTuning.WAR_MAX_EXHAUSTION
				&& r.treasury >= WarTuning.WAR_UPKEEP_MONTHS * Incomes.upkeep(w, r) && !Relations.inWar(w, r.id)
				&& !Relations.facesHorde(w, r);
	}

	/**
	 * 0.005 x (1 + mil/3) a month, x 1.5 bold, x 0.6 cautious; x 0.25 in winter, x 1.5 in spring.
	 */
	static double chance(World w, Realm r) {
		Person ruler = w.person(r.ruler);
		int mil = ruler == null ? 0 : ruler.mil;
		return WarTuning.WAR_CHANCE * (1 + mil / WarTuning.WAR_CHANCE_MIL_DIVISOR)
				* WarTuning.WAR_CHANCE_TEMPER[Persons.side(w, r, Trait.BOLD)]
				* WarTuning.WAR_CHANCE_SEASON[w.season().ordinal()];
	}

	/** A choice among the options with probability in proportion to weight, by one uniform draw. */
	static WarTarget pick(World w, List<WarTarget> options) {
		double total = 0;
		for (WarTarget option : options) {
			total += weight(w, option);
		}
		double draw = w.dice.uniform() * total;
		for (WarTarget option : options) {
			draw -= weight(w, option);
			if (draw < 0) {
				return option;
			}
		}
		return options.get(options.size() - 1);
	}

	/** The pair's weight, x 1.7 if its target's ruler was seated in the last 12 months. */
	public static double weight(World w, WarTarget option) {
		return option.weight() * (fresh(w, option) ? WarTuning.OPPORTUNITY_FACTOR : 1);
	}

	private static boolean fresh(World w, WarTarget option) {
		return w.now() - w.realm(option.realm()).lastSuccession < WarTuning.OPPORTUNITY_MONTHS;
	}

	/**
	 * Opens the war, calls both leaders' allies, and lets those who fear the attacker join against
	 * it.
	 */
	public static War declare(World w, Realm attacker, WarTarget target) {
		Realm defender = w.realm(target.realm());
		List<Integer> attackerAllies = new ArrayList<>(attacker.alliances);
		List<Integer> defenderAllies = new ArrayList<>(defender.alliances);
		War war = w.newWar(attacker.id, defender.id, target.cause(), target.provinces());
		w.stats.warsStarted++;
		Persons.temper(w, attacker).forEach(t -> w.stats.warsUnder[t.ordinal()]++);
		int province = target.provinces().isEmpty() ? World.NONE : target.provinces().get(0);
		w.log(new Event.WarDeclared(w.now(), attacker.id, defender.id, target.cause(), province, attacker.people));
		for (int ally : defenderAllies) {
			if (Opinions.of(w, ally, defender.id) >= WarTuning.DEFENDER_ALLY_MIN_OPINION) {
				Wars.join(w, war, ally, false);
				w.log(new Event.AllyJoined(w.now(), ally, defender.id));
			}
		}
		for (int ally : attackerAllies) {
			callAttackerAlly(w, war, attacker, defender, w.realm(ally));
		}
		coalition(w, war, attacker);
		return war;
	}

	/**
	 * An ally of the attacker joins if its opinion of the attacker is at least 20 and it has no
	 * truce or alliance with the defender; otherwise the alliance ends and the attacker resents the
	 * refusal.
	 */
	private static void callAttackerAlly(World w, War war, Realm attacker, Realm defender, Realm ally) {
		boolean joins = !war.involves(ally.id)
				&& Opinions.of(w, ally.id, attacker.id) >= WarTuning.ATTACKER_ALLY_MIN_OPINION
				&& !ally.underTruce(defender.id, w.month) && !ally.alliances.contains(defender.id);
		if (joins) {
			Wars.join(w, war, ally.id, true);
			w.log(new Event.AllyJoined(w.now(), ally.id, attacker.id));
		} else {
			Wars.endAlliance(w, attacker.id, ally.id);
			attacker.addModifier(ally.id, ModKind.REFUSED_CALL);
			w.log(new Event.CallRefused(w.now(), ally.id, attacker.id));
		}
	}

	/**
	 * Each KINGDOM or CITY bordering the attacker, not allied to it, not under truce with it, and
	 * whose opinion of it is -50 or lower, joins the defender with chance 0.5.
	 */
	private static void coalition(World w, War war, Realm attacker) {
		for (Realm r : w.landed()) {
			boolean free = !war.involves(r.id) && !r.alliances.contains(attacker.id)
					&& !r.underTruce(attacker.id, w.month) && Borders.adjacent(w, r.id, attacker.id);
			if (free && Opinions.of(w, r.id, attacker.id) <= WarTuning.COALITION_MAX_OPINION
					&& w.dice.chance(WarTuning.COALITION_CHANCE)) {
				Wars.join(w, war, r.id, false);
				w.log(new Event.Coalition(w.now(), r.id, attacker.id));
			}
		}
	}
}
