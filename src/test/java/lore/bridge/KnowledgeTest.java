package lore.bridge;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import lore.ground.Ground;
import lore.strategic.Simulation;
import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.Age;
import lore.strategic.model.Power;
import lore.strategic.model.PowerEvents;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import org.junit.jupiter.api.Test;

/** Code design stage 8, test 1: everyone knows what everyone knows. */
class KnowledgeTest {
	private static final int SEEDS = 5, MAX_SEED = 60, YEARS = 10, QUIET_MONTHS = 3, A_YEAR = 12;

	/**
	 * After ten years of play, on seeds with a war, until five are checked and one of their wars is
	 * over a year old.
	 */
	@Test
	void everyTownsCommonHoldsItsHolderItsRulerAndEveryWarOfItsRealm() {
		int oldWars = 0, seeds = 0;
		for (long seed = 1; seed <= MAX_SEED && (seeds < SEEDS || oldWars == 0); seed++) {
			World w = WorldGen.generate(seed, World.NONE);
			Schedule schedule = Simulation.schedule();
			Ledger ledger = new Ledger();
			int history = WorldStore.HISTORY_YEARS * WorldTuning.MONTHS_PER_YEAR, played = YEARS * A_YEAR;
			for (int m = 0; m < history + played; m++) {
				int before = w.log.size();
				schedule.month(w);
				if (m == history - 1) {
					ledger.base(w);
				} else if (m >= history) {
					ledger.month(w, before);
				}
			}
			if (w.wars.isEmpty()) {
				continue;
			}
			seeds++;
			int[][] days = Ground.days(w);
			for (Province t : w.provinces) {
				Realm owner = w.realm(t.owner);
				// A town with no recent event there and a ruler not new: what it knows has had time to come.
				if (t.wild() || owner == null || owner.reignStart > w.month - QUIET_MONTHS || w.log.events().stream()
						.anyMatch(e -> e.month() > w.month - QUIET_MONTHS && e.namedProvinces().contains(t.id))) {
					continue;
				}
				Knowledge k = new Knowledge(w, ledger, days, t.id, (played + 1) * WorldStore.MINUTES_PER_MONTH - 1,
						World.NONE, null, false);
				List<String> common = Panel.common(w, k);
				assertTrue(has(common, t.name + " is held by " + owner.name), seed + ": " + common);
				assertTrue(has(common, owner.name + " is ruled by " + w.person(owner.ruler).name),
						seed + ": " + common);
				for (War war : w.wars.stream().filter(x -> x.start <= w.month - QUIET_MONTHS).toList()) {
					for (int enemy : war.involves(owner.id) ? war.side(!war.onAttackerSide(owner.id))
							: List.<Integer> of()) {
						Realm a = w.realm(Math.min(owner.id, enemy)), b = w.realm(Math.max(owner.id, enemy));
						assertTrue(has(common, a.name + " is at war with " + b.name), seed + ": " + common);
						oldWars += war.start < w.month - A_YEAR ? 1 : 0;
					}
				}
			}
		}
		assertTrue(seeds >= SEEDS && oldWars > 0, seeds + " seeds, " + oldWars + " wars over a year old");
	}

	/**
	 * Code design legends, section 4: an Age turned by a company, which has no seat, is told from
	 * the lair where it was turned, and reaches a town only by the road from there.
	 */
	@Test
	void anAgeTurnedByACompanyIsHeardByTheRoadFromTheLair() {
		World w = WorldGen.generate(1, World.NONE);
		Schedule schedule = Simulation.schedule();
		for (int m = 0; m < WorldStore.HISTORY_YEARS * WorldTuning.MONTHS_PER_YEAR; m++) {
			schedule.month(w);
		}
		Realm company = w.living(RealmKind.COMPANY).getFirst();
		Power power = w.powers.getFirst();
		int id = w.log(new PowerEvents.AgeTurned(w.month, Age.MYTH, Age.LEGENDS, power.id, company.id, World.NONE));
		int[][] days = Ground.days(w);
		Province town = java.util.Arrays.stream(w.provinces).filter(p -> !p.wild() && days[power.lair][p.id] > 0)
				.findFirst().orElseThrow();
		Knowledge k = new Knowledge(w, new Ledger(), days, town.id, 0, World.NONE, null, false);
		assertEquals(company.capital, World.NONE);
		assertEquals(WorldStore.eventMinute(w.log.events().get(id), id)
				+ days[power.lair][town.id] * (long) WorldStore.MINUTES_PER_DAY, k.known(id).arrival());
	}

	/** A line as said, with or without the age of its news. */
	private static boolean has(List<String> common, String line) {
		return common.stream().anyMatch(l -> l.equals(line) || l.startsWith(line + " (news "));
	}
}
