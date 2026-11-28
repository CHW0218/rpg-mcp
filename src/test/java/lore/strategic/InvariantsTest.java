package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import lore.strategic.gen.WorldGen;
import lore.strategic.model.Army;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.War;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.people.PeopleTuning;
import lore.strategic.shared.Relations;
import lore.strategic.war.WarTuning;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Spec 15: invariants checked every month for 100 years on 5 seeds. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class InvariantsTest {
	private static final int YEARS = 100;

	@ParameterizedTest
	@ValueSource(longs = {1, 2, 3, 4, 5})
	void holdEveryMonth(long seed) {
		World w = WorldGen.generate(seed, World.NONE);
		for (int month = 0; month < YEARS * WorldTuning.MONTHS_PER_YEAR; month++) {
			Simulation.schedule().month(w);
			checkProvinces(w);
			checkRealms(w);
			checkArmiesAndWars(w);
		}
	}

	private static void checkProvinces(World w) {
		for (Province p : w.provinces) {
			String at = "province " + p.id + " month " + w.month;
			int shares = 0;
			for (int share : p.peoples) {
				assertTrue(share >= 0, at);
				shares += share;
			}
			assertEquals(WorldTuning.SHARE_TOTAL, shares, at);
			assertTrue(p.prosperity >= WorldTuning.PROSPERITY_MIN && p.prosperity <= p.terrain.cap(), at);
			assertTrue(p.devastation >= 0 && p.devastation <= WorldTuning.DEVASTATION_MAX, at);
			assertTrue(p.unrest >= 0 && p.unrest <= WorldTuning.UNREST_MAX, at);
			assertTrue(p.fort >= 0 && p.fort <= WorldTuning.FORT_MAX, at);
			assertTrue(p.owner == World.NONE || w.alive(p.owner), at + " dead owner");
			assertTrue(p.controller == World.NONE || w.alive(p.controller), at + " dead controller");
			assertTrue(p.siege == null || w.alive(p.siege.besieger), at + " dead besieger");
			assertTrue(p.controller == p.owner || Relations.hostile(w, p.owner, p.controller),
					at + " controller differs from owner outside war, horde or revolt");
			assertTrue(p.sites.size() <= WorldTuning.MAX_SITES, at);
			int lairs = 0;
			for (Site s : p.sites) {
				assertTrue(s.tier() >= WarTuning.SITE_TIER_MIN && s.tier() <= WarTuning.SITE_TIER_MAX, at);
				lairs += s.kind() == SiteKind.LAIR ? 1 : 0;
			}
			assertTrue(lairs <= 1, at);
		}
	}

	private static void checkRealms(World w) {
		for (Realm r : w.living()) {
			String at = "realm " + r.id + " month " + w.month;
			assertTrue(r.step >= WorldTuning.STEP_MIN && r.step <= WorldTuning.STEP_MAX, at);
			assertTrue(r.tokens >= -WorldTuning.STEP_TOKENS && r.tokens < WorldTuning.STEP_TOKENS, at);
			assertTrue(r.exhaustion >= 0 && r.exhaustion <= WorldTuning.EXHAUSTION_MAX, at);
			assertTrue(r.manpower >= 0 && r.manpower <= r.maxManpower, at);
			assertTrue(r.generals.size() <= PeopleTuning.MAX_GENERALS, at);
			assertTrue(r.alliances.size() <= WorldTuning.MAX_ALLIANCES, at);
			for (int ally : r.alliances) {
				assertTrue(w.alive(ally) && w.realm(ally).alliances.contains(r.id), at + " one-sided alliance");
			}
			if (r.kind.landed()) {
				assertEquals(r.id, w.provinces[r.capital].owner, at + " capital");
				checkStats(w.person(r.ruler), at);
				assertEquals(r.house, w.person(r.ruler).house, at + " ruler of another house");
				r.kin.forEach(kin -> checkStats(w.person(kin), at));
				r.generals.forEach(general -> checkStats(w.person(general), at));
				long civilWars = w.wars.stream().filter(war -> w.realm(war.attacker).pretenderOf == war.defender
						&& (war.attacker == r.id || war.defender == r.id)).count();
				assertTrue(civilWars <= 1, at + " two civil wars");
				assertTrue(r.pretenderOf == World.NONE || civilWars == 1, at + " a pretender's realm without its war");
			}
		}
	}

	private static void checkStats(Person p, String at) {
		if (p == null) {
			return;
		}
		assertTrue(p.alive, at + " dead person in office");
		for (int stat : new int[] {p.mil, p.dip, p.adm}) {
			assertTrue(stat >= 0 && stat <= WorldTuning.STAT_MAX, at);
		}
	}

	private static void checkArmiesAndWars(World w) {
		for (Army a : w.armies) {
			String at = "army " + a.id + " month " + w.month;
			assertTrue(a.size >= WorldTuning.MIN_ARMY, at + " under 100");
			assertTrue(w.alive(a.realm), at + " of a dead realm");
			assertTrue(w.armiesAt(a.province).contains(a), at);
		}
		for (War war : w.wars) {
			String at = "war " + war.id + " month " + w.month;
			assertTrue(w.alive(war.attacker) && w.alive(war.defender), at + " dead leader");
			assertTrue(Math.abs(war.score) <= WarTuning.BATTLE_SCORE_MAX, at);
		}
	}
}
