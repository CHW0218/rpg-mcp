package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import lore.bridge.Worlds;
import lore.ground.Ground;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.troubles.Troubles;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;

/** Faults the fourth play-test's year found in work, describe and ages. */
class LoreLongPlayTest {
	private static final int WEEK = 7 * MINUTES_PER_DAY, CHILDHOOD_YEARS = 12;

	@Test
	void aWallTakenAgainIsPaidItsOwnDaysAndBackPayOwedDoesNotStopATaking() throws Exception {
		var found = find("a town whose fort has no garrison", 60,
				w -> Arrays.stream(w.provinces)
						.filter(p -> !p.wild() && p.fort > 0 && w.realm(p.owner) != null
								&& Ground.bands(w, p.id).stream().noneMatch(b -> b.realm() == p.owner))
						.findFirst().orElse(null));
		Province town = found.it();
		try (Engine engine = engine(tempDb("lore-wall-again"))) {
			String campaign = campaign(engine, found.seed(), town.name);
			advanceMonths(engine, campaign, found.months());
			String wall = "arms:p" + town.id + ":wall", realm = found.world().realm(town.owner).name;
			Map<?, ?> first = served(engine, campaign, wall, null);
			assertEquals(first.get("owed"), first.get("gp"));
			// The second taking is owed its own week, not the first's less what the first was paid.
			Map<?, ?> second = served(engine, campaign, wall, realm);
			assertEquals(List.of(0, first.get("owed")), List.of(second.get("gp"), second.get("owed")));
			// Work done and only owed for does not stop a new taking; what it is owed stays its own.
			String third = (String) act(engine, campaign, Map.of("deed", "take", "lead", wall)).get("quest");
			assertNotEquals(second.get("quest"), third);
			assertEquals(first.get("owed"),
					((Map<?, ?>) act(engine, campaign, Map.of("deed", "claim", "quest", second.get("quest")))
							.get("pay")).get("owed"));
		}
	}

	/**
	 * Takes the wall, serves a week, empties the treasury of {@code robbed} if named, and claims:
	 * the claim's pay, with the quest.
	 */
	private static Map<?, ?> served(Engine engine, String campaign, String wall, String robbed) {
		String quest = (String) act(engine, campaign, Map.of("deed", "take", "lead", wall)).get("quest");
		LoreSecondNowTest.rest(engine, campaign, WEEK);
		while (robbed != null && treasury(engine, campaign, robbed) > 0) {
			act(engine, campaign, Map.of("deed", "rob", "realm", robbed, "seen", false, "coin",
					Math.min(500, treasury(engine, campaign, robbed))));
		}
		Map<String, Object> pay = new java.util.HashMap<>(
				(Map<String, Object>) act(engine, campaign, Map.of("deed", "claim", "quest", quest)).get("pay"));
		pay.put("quest", quest);
		return pay;
	}

	@Test
	void aPlaceMayNameTheHousesOfItsOwnFeud() throws Exception {
		// The session's case: House Gard of Ald's feud, a name no person, realm or town has.
		var found = find("a town whose feud names a house the world has no other name for", 60,
				w -> Arrays.stream(w.provinces).filter(p -> !p.wild())
						.flatMap(p -> Troubles.of(p).stream().filter(t -> t.kind() == TroubleKind.FEUD)
								.map(t -> Map.entry(p, house(Worlds.foes(w, p.id, t)))))
						.filter(e -> !Worlds.named(w).contains(e.getValue())).findFirst().orElse(null));
		Province town = found.it().getKey();
		String house = found.it().getValue();
		try (Engine engine = engine(tempDb("lore-feud-names"))) {
			String campaign = campaign(engine, found.seed(), town.name);
			advanceMonths(engine, campaign, found.months());
			String matter = "The quarrel of " + house + " and its rival is all the talk.";
			assertEquals(matter,
					((Map<?, ?>) act(engine, campaign, Map.of("deed", "describe", "of",
							ref(engine, campaign, "p" + town.id + "/town"), "matter", matter)).get("written"))
							.get("matter"));
		}
	}

	private static String house(String foes) {
		return foes.substring("House ".length(), foes.indexOf(" against "));
	}

	@Test
	void aYearNamedIsOneOfThePersonsOwnAndNotOfTheirChildhood() throws Exception {
		var found = find("a living person crowned as a child", 60, w -> w.log.events().stream()
				.filter(e -> e instanceof Event.Regency r && r.heirAge() < CHILDHOOD_YEARS && w.person(r.heir()).alive)
				.map(e -> (Event.Regency) e).reduce((a, z) -> z).orElse(null));
		World w = found.world();
		Event.Regency crowned = found.it();
		try (Engine engine = engine(tempDb("lore-flesh-years"))) {
			String campaign = campaign(engine, found.seed(), null);
			advanceMonths(engine, campaign, found.months());
			String of = "person:" + crowned.heir(), name = w.person(crowned.heir()).name;
			int year = crowned.month() / 12 + 1;
			assertTrue(refused(engine, campaign,
					Map.of("deed", "describe", "of", of, "past", "Crowned in year " + year + "."))
					.contains("names the year '" + year + "', before " + name + ","));
			// The play-test's Chinese year: "in year 1 he opened the inn".
			assertTrue(refused(engine, campaign, Map.of("deed", "describe", "of", of, "past", "第1年起开了这间酒馆。"))
					.contains("names the year '1', which is not the year of anything"));
		}
	}

	@Test
	void aMetHandAgesWithTheWorld() throws Exception {
		try (Engine engine = engine(tempDb("lore-ages"))) {
			String campaign = campaign(engine, 7, "Garewick");
			long id = Ref.id(
					(String) act(engine, campaign, Map.of("deed", "meet", "role", "innkeeper")).get("character"),
					Ref.CHARACTER);
			int met = (int) view(engine, campaign, Map.of("of", "who", "role", "innkeeper")).get("age");
			advanceYears(engine, campaign, 1);
			assertEquals(List.of(met + 1, met + 1),
					List.of(view(engine, campaign, Map.of("of", "who", "role", "innkeeper")).get("age"),
							engine.db().read(tx -> tx.get("character", id).integer("age"))));
		}
	}
}
