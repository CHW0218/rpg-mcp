package lore.strategic.companies;

import lore.strategic.kernel.Armies;
import lore.strategic.kernel.Battle;
import lore.strategic.kernel.BattleResult;
import lore.strategic.kernel.Companies;
import lore.strategic.kernel.Effects;
import lore.strategic.kernel.KillPerson;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Army;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Rounding;
import lore.strategic.model.Site;
import lore.strategic.model.World;

/** A company on a RECLAIM contract fighting the lair in its province (spec 9.2). */
public final class LairFights {
	private LairFights() {
	}

	/**
	 * Each company standing in its target province with a lair fights it, unless it fought an army
	 * this month.
	 */
	public static void monthly(World w) {
		for (Realm c : w.living(RealmKind.COMPANY)) {
			Army army = Companies.army(w, c);
			if (c.company.state != CompanyState.RECLAIM || army == null || army.province != c.company.target
					|| army.lastBattle == w.month) {
				continue;
			}
			Province p = w.provinces[army.province];
			if (p.lair() != null) {
				fight(w, c, army, p);
			}
		}
	}

	/**
	 * The battle rule with the company attacking: the lair defends with 600 x tier, no leader, the
	 * terrain bonus and no fort. A win lowers the tier by 1 and a rout by 2; the company takes the
	 * attacker's losses and does not retreat.
	 */
	public static BattleResult fight(World w, Realm c, Army army, Province p) {
		Site lair = p.lair();
		Person leader = w.person(army.leader);
		int attack = w.dice.d(WorldTuning.BATTLE_DIE) + (leader == null ? 0 : leader.mil);
		int defence = w.dice.d(WorldTuning.BATTLE_DIE) + p.terrain.defence();
		int edge = Battle.edge(army.size, CompaniesTuning.LAIR_SIZE_PER_TIER * lair.tier());
		BattleResult result = BattleResult.of(attack + edge - defence);
		army.lastBattle = w.month;
		if (result.attackerWon()) {
			p.setLairTier(
					lair.tier() - (result.rout() ? CompaniesTuning.LAIR_ROUT_TIERS : CompaniesTuning.LAIR_WIN_TIERS));
			if (p.lair() == null) {
				p.addDevastation(-CompaniesTuning.LAIR_CLEAR_DEVASTATION);
				w.log(new Event.LairCleared(w.now(), c.id, p.id));
			}
		}
		if (leader != null && w.dice.chance(result.deathChance(true))) {
			w.log(new Event.LeaderKilled(w.now(), leader.id, c.id, p.id));
			Effects.apply(w, new KillPerson(c.id, leader.id));
		}
		Armies.lose(w, army, Rounding.loss(army.size, result.attackerLoss()));
		return result;
	}
}
