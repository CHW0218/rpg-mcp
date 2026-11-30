package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.Map;
import lore.bridge.Worlds;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.rules.Money;

/**
 * Faults of play-test 6: a band at a place the world did not make (a bear den the game master drew)
 * is still in its province, so a fight there ends, time passes and the keep is charged for all who
 * are with the band; a stride says the days it pays for.
 */
class LoreFaultsTest {
	private static final class Found {
		static final LoreBridgeTest.Found<Province> IT = find("a town with two hands to hire", 12,
				w -> java.util.Arrays.stream(w.provinces)
						.filter(p -> !p.wild() && p.owner != World.NONE && Worlds.hands(w, p.id).size() >= 3
								&& Worlds.hireable(w, p.id, 1, 300_000) && Worlds.hireable(w, p.id, 2, 300_000))
						.findFirst().orElse(null));
	}

	@Test
	void aBandAtAPlaceTheWorldDidNotMakeIsStillInItsProvince() throws Exception {
		Province town = Found.IT.it();
		try (Engine engine = engine(tempDb("lore-faults-den"))) {
			String campaign = campaign(engine, Found.IT.seed(), town.name);
			advanceMonths(engine, campaign, Found.IT.months());
			LoreBargainTest.rich(engine, campaign);
			for (int i = 1; i <= 2; i++) {
				act(engine, campaign, Map.of("deed", "promise", "to",
						Worlds.hands(Found.IT.world(), town.id).get(i).name(), "days", 7, "judged", "willing"));
			}
			String den = (String) engine.world()
					.materialize(op(), campaign, null, map("name", "Bear den", "kind", "SITE"), "GM").get("ref");
			engine.world().move(op(), campaign, den, null, true, 1, "to the den");
			assertTrue(view(engine, campaign, Map.of("of", "here")).toString().contains(town.name));
			long cid = Ref.id(campaign, Ref.CAMPAIGN);
			long keep = Money
					.parseCp((String) view(engine, campaign, Map.of("of", "market")).get("keep_per_head_a_day"));
			RpgTools rpg = new RpgTools();
			rpg.engine = engine;
			Map<String, Object> stride = ok(rpg.restTime("ADVANCE", campaign, op(), Map.of("minutes", 36 * 60)));
			assertTrue(((String) stride.get("passed")).startsWith("36 hours and 1 new day passed"), stride::toString);
			assertEquals(3 * keep, keepPaid(engine, cid), "a day's keep for each of the three, once");
		}
	}

	private static long keepPaid(Engine engine, long cid) {
		return engine.db().read(tx -> tx.count("SELECT COALESCE(SUM(r.amount_cp), 0) FROM cash_flow_run r JOIN "
				+ "cash_flow f ON f.id = r.cash_flow_id WHERE f.campaign_id = ? AND f.name = 'Keep of the band' AND "
				+ "r.status = 'PAID'", cid));
	}
}
