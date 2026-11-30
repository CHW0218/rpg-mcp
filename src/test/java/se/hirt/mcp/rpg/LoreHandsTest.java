package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lore.bridge.Worlds;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import org.junit.jupiter.api.Test;

/** The long-campaign fixes the kernel kept: who is for hire, and a wage left unpaid paid off. */
class LoreHandsTest {
	private static final long GP = 100, PURSE = 3000 * GP;

	/** A town with three hands a band with a full purse can hire. */
	private static final class Found {
		static final LoreBridgeTest.Found<Province> IT = find("a town with three hands to hire", 12,
				w -> Arrays.stream(w.provinces)
						.filter(p -> !p.wild() && p.owner != World.NONE && hireable(w, p).size() >= 3).findFirst()
						.orElse(null));
	}

	@Test
	void aHandWithTheBandDeadOrGoneHomeIsNotForHire() throws Exception {
		List<String> names = hireable(Found.IT.world(), Found.IT.it()).subList(0, 3);
		try (Engine engine = engine(tempDb("lore-hands-gone"))) {
			String campaign = at(engine);
			List<String> known = names.stream().map(n -> knownAs(engine, campaign, n)).toList();
			List<?> before = (List<?>) view(engine, campaign, Map.of("of", "who", "role", "sellsword")).get("hands");
			List<String> characters = known.stream().map(k -> hire(engine, campaign, k, 7)).toList();
			engine.party().updateMembership(op(), campaign, characters.get(1), "LEAVE", "went home");
			engine.runtime().applyRuntimeChange(op(), campaign, characters.get(2),
					Map.of("kind", "DAMAGE", "amount", 1000, "reason", "a fall"));
			List<?> shown = (List<?>) view(engine, campaign, Map.of("of", "who", "role", "sellsword")).get("hands");
			// Those left are as they were: hiring one changes no one else.
			assertEquals(before.stream().filter(h -> !names.contains(((Map<?, ?>) h).get("name"))).toList(), shown);
			List<String> why = List.of("is with the band", "left the band", "is dead");
			for (int i = 0; i < names.size(); i++) {
				String name = names.get(i);
				assertTrue(shown.stream().noneMatch(h -> name.equals(((Map<?, ?>) h).get("name"))), shown::toString);
				Map<String, Object> again = act(engine, campaign,
						Map.of("deed", "promise", "to", known.get(i), "days", 7, "judged", "willing"));
				assertEquals(List.of("nothing came of it", name + " " + why.get(i)),
						List.of(again.get("did"), again.get("because")));
			}
		}
	}

	@Test
	void aWageLeftUnpaidIsOwedUntilItIsGiven() throws Exception {
		String name = hireable(Found.IT.world(), Found.IT.it()).getFirst();
		try (Engine engine = engine(tempDb("lore-hands-owed"))) {
			String campaign = at(engine);
			String hand = knownAs(engine, campaign, name);
			hire(engine, campaign, hand, 1);
			engine.accounts().transfer(op(), campaign, LoreBindTest.pcRef(engine, campaign), "WORLD",
					LoreBindTest.purse(engine, campaign) + " cp", "spent");
			for (int day = 0; day < 1 + 5 + 1; day++) {
				engine.sessions().advanceTime(op(), campaign, MINUTES_PER_DAY, "a day");
			}
			int owed = owed(engine, campaign, hand);
			assertTrue(owed > 0);
			LoreBargainTest.rich(engine, campaign);
			act(engine, campaign, Map.of("deed", "give", "to", hand, "coin", owed / 2 + " gp", "judged", "willing"));
			assertEquals(owed - owed / 2, owed(engine, campaign, hand));
			act(engine, campaign,
					Map.of("deed", "give", "to", hand, "coin", owed - owed / 2 + " gp", "judged", "willing"));
			assertEquals(0, owed(engine, campaign, hand));
		}
	}

	/**
	 * Code design polish, section 5: a hand's place is held again a season after the hand was
	 * hired, by someone new.
	 */
	@Test
	void aHandsPlaceIsHeldAgainASeasonAfterTheyWereHired() throws Exception {
		String name = hireable(Found.IT.world(), Found.IT.it()).getFirst();
		try (Engine engine = engine(tempDb("lore-hands-again"))) {
			String campaign = at(engine);
			long cid = se.hirt.mcp.rpg.protocol.Ref.id(campaign, "campaign");
			String cause = Worlds.hands(Worlds.world(engine.db(), cid), Found.IT.it().id).stream()
					.filter(h -> h.name().equals(name)).findFirst().orElseThrow().cause();
			String known = knownAs(engine, campaign, name);
			hire(engine, campaign, known, 120);
			advanceMonths(engine, campaign, 4);
			List<String> there = Worlds.hands(Worlds.world(engine.db(), cid), Found.IT.it().id).stream()
					.filter(h -> h.cause().equals(cause)).map(Worlds.Hand::name).toList();
			assertFalse(there.isEmpty() || there.contains(name), there::toString);
		}
	}

	/**
	 * The names of the town's hands the band could hire, in their order, past the rough one (half a
	 * wage).
	 */
	private static List<String> hireable(World w, Province p) {
		List<Worlds.Hand> hands = Worlds.hands(w, p.id);
		return IntStream.range(1, hands.size()).filter(i -> Worlds.hireable(w, p.id, i, PURSE))
				.mapToObj(i -> hands.get(i).name()).toList();
	}

	private static String at(Engine engine) {
		String campaign = campaign(engine, Found.IT.seed(), Found.IT.it().name);
		advanceMonths(engine, campaign, Found.IT.months());
		LoreBargainTest.rich(engine, campaign);
		return campaign;
	}

	/** A hand as the views show them: a bare name may be a place's too. */
	private static String knownAs(Engine engine, String campaign, String name) {
		return ((List<?>) view(engine, campaign, Map.of("of", "who", "role", "sellsword")).get("hands")).stream()
				.map(h -> (Map<?, ?>) h).filter(h -> name.equals(h.get("name"))).findFirst()
				.map(h -> (String) h.get("known_as")).orElseThrow();
	}

	/** Hired for {@code days} in hand; their character. */
	private static String hire(Engine engine, String campaign, String hand, int days) {
		Map<String, Object> hired = act(engine, campaign,
				Map.of("deed", "promise", "to", hand, "days", days, "judged", "willing"));
		assertEquals("yes", ((Map<?, ?>) hired.get("consent")).get("answer"), hired::toString);
		return (String) hired.get("character");
	}

	/** What the hand who left wants of the band, in gp; 0 when nothing is owed. */
	private static int owed(Engine engine, String campaign, String hand) {
		return ((List<?>) view(engine, campaign, Map.of("of", "person", "who", hand)).get("wants")).stream()
				.map(x -> (Map<?, ?>) x).filter(x -> "claim".equals(x.get("ends_by"))).mapToInt(x -> n(x.get("pay")))
				.sum();
	}
}
