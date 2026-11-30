package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.act;
import static se.hirt.mcp.rpg.LoreDeedTest.view;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lore.bridge.Worlds;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * One wronged, owed or with a bargain broken acts on it after a wait set by its weight and their
 * nature (CODE-DESIGN-POLISH 4); a stride stops when they come to the band. Seed 7, the long
 * session's: a year.
 */
class LoreRedressTest {
	private static final int YEAR = 365, LEFT_DAYS = 7, FEW = 2, MANY = 6;
	private static final String WRATHFUL = "does not forgive a broken bargain";

	@Test
	void aBandThatWrongsAndOwesNobodyIsNotComeTo() throws Exception {
		try (Engine engine = engine(tempDb("lore-redress-none"))) {
			String c = campaign(engine, 7, "Baunthor");
			assertEquals(List.of(), year(engine, c));
		}
	}

	@Test
	void aDebtAWrongAndABargainBrokenBringTheirHoldersTheWrathfulFirst() throws Exception {
		try (Engine engine = engine(tempDb("lore-redress-some"))) {
			// A town with a trouble its reeve wants ended, and one there who does not forgive.
			var found = find("a reeve's trouble and a wrathful local", 1,
					x -> java.util.Arrays.stream(x.provinces)
							.filter(p -> !p.wild() && p.owner != World.NONE
									&& lore.strategic.troubles.Troubles.of(p).stream()
											.anyMatch(t -> t.kind() != lore.strategic.model.TroubleKind.FEUD)
									&& ROLES.stream().anyMatch(r -> Worlds.rules(x, p.id, r).contains(WRATHFUL)))
							.findFirst().orElse(null));
			String c = campaign(engine, found.seed(), found.it().name);
			advanceMonths(engine, c, found.months());
			World w = Worlds.world(engine.db(), 1);
			int gimur = found.it().id;
			// A bargain broken with the reeve; harm done to one who does not forgive.
			Map<?, ?> lead = LoreDeedTest.leads(engine, c, 0).stream()
					.filter(l -> List.of("reeve", "steward").contains(role(l))).findFirst()
					.orElseThrow(() -> new AssertionError(LoreDeedTest.leads(engine, c, 0)));
			act(engine, c, Map.of("deed", "promise", "to", "reeve", "what", lead.get("id"), "judged", "willing"));
			act(engine, c, Map.of("deed", "promise", "to", "reeve", "what", lead.get("id"), "terms", "break"));
			String struck = ROLES.stream().filter(r -> Worlds.rules(w, gimur, r).contains(WRATHFUL)).findFirst()
					.orElseThrow();
			String wrathful = (String) view(engine, c, Map.of("of", "who", "role", struck)).get("name");
			act(engine, c, Map.of("deed", "harm", "to", struck, "how", "struck in the street", "seen", true));
			Map<?, ?> hand = (Map<?, ?>) ((List<?>) view(engine, c, Map.of("of", "who", "role", "sellsword"))
					.get("hands")).getFirst();
			act(engine, c, Map.of("deed", "promise", "to", hand.get("known_as"), "days", 1, "judged", "willing"));
			engine.accounts().transfer(op(), c, LoreBindTest.pcRef(engine, c), "WORLD",
					LoreBindTest.purse(engine, c) + " cp", "spent");
			for (int day = 0; day < LEFT_DAYS; day++) {
				engine.sessions().advanceTime(op(), c, MINUTES_PER_DAY, "a day");
			}
			List<String> came = year(engine, c).stream().filter(l -> l.contains("amends")).toList();
			assertTrue(came.size() >= FEW && came.size() <= MANY, came.toString());
			assertTrue(came.getFirst().startsWith(wrathful), came.toString());
		}
	}

	private static final List<String> ROLES = List.of("innkeeper", "smith", "elder", "priest", "healer");

	/** What came to the band in a year of strides, each stopped where someone came. */
	private static List<String> year(Engine engine, String c) {
		RpgTools rpg = new RpgTools();
		rpg.engine = engine;
		long end = engine.db().read(tx -> GameTime.currentSeq(tx, id(c))) + YEAR * (long) MINUTES_PER_DAY;
		List<String> came = new ArrayList<>();
		for (long now = end - YEAR * (long) MINUTES_PER_DAY; now < end;) {
			Map<String, Object> stride = ok(rpg.restTime("ADVANCE", c, op(), Map.of("minutes", (int) (end - now))));
			came.addAll(LoreDeedTest.lines(stride.getOrDefault("came", List.of())));
			now = engine.db().read(tx -> GameTime.currentSeq(tx, id(c)));
		}
		return came;
	}

	private static long id(String campaign) {
		return se.hirt.mcp.rpg.protocol.Ref.id(campaign, se.hirt.mcp.rpg.protocol.Ref.CAMPAIGN);
	}

	/** The office a lead's holder holds: "Thrdun the reeve, reeve of Gimur" is the reeve. */
	private static String role(Map<?, ?> lead) {
		String holder = (String) lead.get("holder");
		return holder == null ? "" : holder.substring(holder.indexOf(", ") + 2).split(" ")[0];
	}
}
