package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import lore.bridge.Worlds;
import lore.ground.Ground;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.SeededDice;
import lore.strategic.model.Site;
import lore.strategic.model.World;
import lore.strategic.report.ChronicleText;
import lore.strategic.shared.Names;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;

/** Code design nature, section 6: what the world shows comes from its causes. */
class LoreNatureTest {
	private static final int YEAR = 12, CHILDHOOD = 12 * YEAR, SEEDS = 10;
	private static final List<String> ROLES = List.of("reeve", "innkeeper", "smith", "priest", "elder", "healer");
	/** Temper in dealings, said aloud, those that bear most first (section 2). */
	private static final List<List<String>> RULES = List.of(List.of("grasping", "offers less than the going rate"),
			List.of("open-handed", "pays a little over"),
			List.of("suspicious", "does not deal with strangers: the band must be known to their realm"),
			List.of("trusting", "takes a stranger's word"), List.of("wrathful", "does not forgive a broken bargain"),
			List.of("patient", "lets a slight pass once"), List.of("proud", "does not raise an offer once made"),
			List.of("humble", "can be argued up"), List.of("plain-spoken", "says what the work is and what it risks"),
			List.of("guarded", "says less than they know"));
	/**
	 * A word of what a vault holds by each value its makers may honour, in the order of Value
	 * (section 3).
	 */
	private static final List<String> GOODS = List.of("grave goods", "oath-rings", "coin", "arms", "reliquary",
			"fine tools", "feasting cups", "law-stones", "fetters", "regalia", "cipher", "warden");

	@Test
	void aRulerWhoTookTheThroneByForceHasThatAsMarkOnEveryCallAndAfterARebuild() throws Exception {
		var found = find("a ruler who took the throne by force", 1, w -> w.landed().stream()
				.map(r -> IntStream.range(0, w.log.size())
						.filter(i -> w.log.events().get(i) instanceof Event.Usurped u && u.pretender() == r.ruler
								&& u.realm() == r.id)
						.boxed().reduce((a, b) -> b).orElse(null))
				.filter(Objects::nonNull).findFirst().orElse(null));
		World w = found.world();
		Event.Usurped taken = (Event.Usurped) w.log.events().get(found.it());
		Person p = w.person(taken.pretender());
		try (Engine engine = engine(tempDb("lore-nature-ruler"))) {
			String campaign = campaign(engine, found.seed(), null);
			advanceMonths(engine, campaign, found.months());
			Map<String, Object> ask = Map.of("of", "person", "who", "person:" + p.id);
			Map<?, ?> nature = (Map<?, ?>) view(engine, campaign, ask).get("nature");
			String line = line(engine, campaign, w, taken);
			assertEquals(List.of(line, line + " (aged " + (taken.month() - p.birthMonth) / YEAR + ")"),
					List.of(nature.get("made_by"), nature.get("mark")));
			for (String lived : lines(nature.get("lived_through"))) {
				assertTrue(w.log.events().stream()
						.anyMatch(e -> lived.contains(": " + ChronicleText.of(w, e) + " (aged ")), lived);
			}
			assertEquals(nature, view(engine, campaign, ask).get("nature"));
			assertARebuildMatches(engine, campaign);
			assertEquals(nature, view(engine, campaign, ask).get("nature"));
		}
	}

	@Test
	void aLocalLivedThroughWhatTheirTownDidSinceTwelveAndTheGravestIsTheirMark() throws Exception {
		var taken = find("a town taken in its reeve's life", 1, w -> town(w, Event.SiegeWon.class, true));
		var plague = find("a plague before a reeve was twelve", 1, w -> town(w, Event.Plague.class, false));
		for (var found : List.of(taken, plague)) {
			World w = found.world();
			Province p = w.provinces[found.it()[0]];
			Event e = w.log.events().get(found.it()[1]);
			try (Engine engine = engine(tempDb("lore-nature-local"))) {
				String campaign = campaign(engine, found.seed(), p.name);
				advanceMonths(engine, campaign, found.months());
				Map<?, ?> nature = (Map<?, ?>) view(engine, campaign, Map.of("of", "who", "role", "reeve"))
						.get("nature");
				int birth = birth(w, p);
				String line = line(engine, campaign, w, e) + " (aged " + Math.floorDiv(e.month() - birth, YEAR) + ")";
				if (found == taken) {
					assertEquals(List.of(line, line),
							List.of(nature.get("mark"), lines(nature.get("lived_through")).getFirst()));
				} else {
					assertTrue(lines(nature.containsKey("lived_through") ? nature.get("lived_through") : List.of())
							.stream().noneMatch(l -> l.contains(ChronicleText.of(w, e))));
				}
			}
		}
	}

	@Test
	void theOfficersAndHandsOfATownAreDrawnApartAndTheirRulesFollowTemper() throws Exception {
		int people = 0, repeated = 0;
		boolean grasping = false;
		try (Engine engine = engine(tempDb("lore-nature-sets"))) {
			for (long seed = 1; seed <= SEEDS; seed++) {
				String campaign = LoreBridgeTest.campaign(engine, seed, null);
				World w = Worlds.world(engine.db(), Ref.id(campaign, Ref.CAMPAIGN));
				Map<Integer, List<String>> shown = new java.util.TreeMap<>();
				for (Province p : w.provinces) {
					if (p.wild() || p.owner == World.NONE) {
						continue;
					}
					List<Map<?, ?>> set = new ArrayList<>(ROLES.stream().map(role -> (Map<?, ?>) view(engine, campaign,
							Map.of("of", "who", "role", role, "place", p.name))).toList());
					((List<?>) view(engine, campaign, Map.of("of", "who", "role", "sellsword", "place", p.name))
							.get("hands")).forEach(h -> set.add((Map<?, ?>) h));
					for (String key : List.of("name", "known_as")) {
						assertEquals(set.size(), set.stream().map(m -> get(m, key)).distinct().count(),
								seed + " " + p.name + " " + key);
					}
					// An officer's mark sets them apart; a hand's names the cause that put them there.
					List<Object> marks = set.stream().map(m -> get(m, "nature.mark")).toList();
					assertEquals(ROLES.size(), marks.subList(0, ROLES.size()).stream().distinct().count());
					assertEquals(Worlds.hands(w, p.id).stream().map(Worlds.Hand::cause).toList(),
							marks.subList(ROLES.size(), marks.size()));
					assertEquals(Worlds.pasts(w, p.id).size(), new HashSet<>(Worlds.pasts(w, p.id)).size());
					for (Map<?, ?> m : set) {
						Map<?, ?> nature = (Map<?, ?>) m.get("nature");
						List<?> temper = (List<?>) nature.get("temper");
						assertEquals(
								RULES.stream().filter(r -> temper.contains(r.get(0))).limit(2).map(r -> r.get(1))
										.toList(),
								Objects.requireNonNullElse(nature.get("rules"), List.of()), m.toString());
						shown.computeIfAbsent(p.owner, o -> new ArrayList<>()).add((String) m.get("known_as"));
					}
					if (!grasping && ((List<?>) get(set.getFirst(), "nature.temper")).contains("grasping")) {
						grasping = lines(
								get(view(engine, campaign, Map.of("of", "person", "role", "reeve", "place", p.name)),
										"nature.rules"))
								.contains("offers less than the going rate");
						assertTrue(grasping);
					}
					assertFalse(Json.write(set).contains("tier"));
				}
				for (List<String> names : shown.values()) {
					people += names.size();
					repeated += names.size() - new HashSet<>(names).size();
				}
			}
		}
		assertTrue(grasping);
		assertTrue(repeated * 100 < people * 3, repeated + " of " + people);
	}

	@Test
	void whatASiteHoldsFollowsWhatMadeIt() throws Exception {
		var found = find("a world with every kind of site and two vaults of one size", 1, LoreNatureTest::sites);
		World w = found.world();
		try (Engine engine = engine(tempDb("lore-nature-sites"))) {
			String campaign = campaign(engine, found.seed(), null);
			advanceMonths(engine, campaign, found.months());
			List<Map<?, ?>> vaults = new ArrayList<>();
			for (Place site : found.it()) {
				go(engine, campaign, ref(engine, campaign, site.key()));
				Map<String, Object> view = view(engine, campaign,
						Map.of("of", "place", "ref", ref(engine, campaign, site.key())));
				assertFalse(Json.write(view).contains("tier"), view::toString);
				Map<?, ?> holds = (Map<?, ?>) view.get("holds");
				List<String> things = lines(holds.get("things"));
				Event made = w.log.events().get(site.cause());
				assertEquals(coin(w, site) == 0 ? "none" : coin(w, site) + " gp", holds.get("coin"), view::toString);
				switch (made) {
				case Event.Battle b -> {
					int pieces = Math.max(1, b.losses() / 200);
					assertTrue(things.getFirst().startsWith((pieces - pieces / 2) + " piece"), things::toString);
					assertTrue(things.getFirst()
							.contains(" of " + Names.people(w.realm(b.loser()).people) + " make, from the "));
				}
				case Event.Uncovered _ -> {
					String maker = ((String) get(view, "nature.people")).split(" ")[1];
					int people = IntStream.range(0, 5).filter(i -> Names.people(i).equals(maker)).findFirst()
							.orElseThrow();
					assertTrue(w.ways[people].honours().stream()
							.anyMatch(v -> things.getFirst().contains(GOODS.get(v.ordinal()))), things::toString);
					vaults.add(holds);
				}
				default -> assertEquals(line(engine, campaign, w, made), get(view, "nature.made_by"));
				}
			}
			assertNotEquals(vaults.get(0), vaults.get(1));
		}
	}

	@Test
	void whatIsWrittenIsCheckedKeptAndRewound() throws Exception {
		try (Engine engine = engine(tempDb("lore-nature-describe"))) {
			String campaign = campaign(engine, 1, null);
			Map<String, Object> reeve = view(engine, campaign, Map.of("of", "who", "role", "reeve"));
			String name = (String) reeve.get("name"), people = (String) reeve.get("people");
			Map<String, Object> ask = Map.of("of", "person", "role", "reeve");
			assertTrue(get(view(engine, campaign, ask), "written.none").toString()
					.startsWith("Nothing yet: before this is first shown"));
			String checkpoint = (String) engine.checkpoints().create(op(), campaign, "before").get("checkpoint");
			Map<String, Object> written = act(engine, campaign,
					Map.of("deed", "describe", "of", name, "topic", "looks", "text", "Grey at the temples."));
			act(engine, campaign, Map.of("deed", "describe", "of", name, "topic", "matter", "text",
					"Back in late December, in 3 days, with two of them."));
			act(engine, campaign,
					Map.of("deed", "describe", "of", people, "topic", "greeting", "text", "A hand on the heart."));
			// Written again, a topic is replaced, and the result says what it held (CODE-DESIGN-POLISH 3).
			Map<String, Object> again = act(engine, campaign,
					Map.of("deed", "describe", "of", name, "topic", "looks", "text", "Bald, a scar on the chin."));
			Map<String, Object> panel = view(engine, campaign, ask);
			assertEquals(
					List.of("Grey at the temples.", "Grey at the temples.", "Bald, a scar on the chin.",
							"A hand on the heart."),
					List.of(written.get("written"), again.get("replaced"), get(panel, "written.looks"),
							get(panel, "written.of the " + people + ".greeting")));
			for (var refusal : List.of(List.of("Served Zorblax once.", "'Zorblax'"),
					List.of("Came back in year 2.", "'2'"), List.of("Owes 40 gp to a friend.", "'40 gp'"),
					List.of("Her cousin rules " + ((String) reeve.get("office")).split(" of ")[1] + ".", "'rules'"))) {
				assertTrue(refused(engine, campaign,
						Map.of("deed", "describe", "of", name, "topic", "past", "text", refusal.get(0)))
						.contains(refusal.get(1)), refusal::toString);
			}
			engine.checkpoints().restore(op(), campaign, checkpoint, "regret");
			assertTrue(get(view(engine, campaign, ask), "written.none").toString().startsWith("Nothing yet"));
		}
	}

	/**
	 * A town of a realm and the newest event of the kind naming it, which its reeve was twelve or
	 * more at ({@code since}: for a town taken, the gravest they lived through) or younger than
	 * twelve at; or null.
	 */
	/** The reeve's month of birth: their age when they took the office, before it. */
	private static int birth(World w, Province p) {
		int start = Worlds.since(w, p.id, "reeve");
		return start - (Worlds.age(w, p.id, "reeve") - (w.month - start) / YEAR) * YEAR;
	}

	private static int[] town(World w, Class<? extends Event> kind, boolean since) {
		for (Province p : w.provinces) {
			if (p.wild() || p.owner == World.NONE) {
				continue;
			}
			int start = Worlds.since(w, p.id, "reeve"), birth = birth(w, p);
			for (int i = w.log.size() - 1; i >= 0; i--) {
				Event e = w.log.events().get(i);
				if (kind.isInstance(e) && e.namedProvinces().contains(p.id)) { // the latest such event decides
					// A mark is drawn with its holder: what happened in their term is lived through, not it.
					if (e.month() >= birth + CHILDHOOD == since && (!since || e.month() <= start)) {
						return new int[] {p.id, i};
					}
					break;
				}
			}
		}
		return null;
	}

	/**
	 * A battlefield, a fallen court, a sacked and a yielded ruin and two vaults of one size; or
	 * null.
	 */
	private static List<Place> sites(World w) {
		// A vault a power of the wild left is a lair, not an uncovered vault.
		List<Place> all = java.util.Arrays.stream(w.provinces).flatMap(p -> Ground.places(w, p.id).stream())
				.filter(s -> s.cause() != World.NONE
						&& (s.kind() != PlaceKind.VAULT || w.log.events().get(s.cause()) instanceof Event.Uncovered))
				.toList();
		List<Place> out = new ArrayList<>();
		for (PlaceKind kind : List.of(PlaceKind.BATTLEFIELD, PlaceKind.FALLEN_COURT)) {
			all.stream().filter(s -> s.kind() == kind).findFirst().ifPresent(out::add);
		}
		for (boolean sacked : List.of(true, false)) {
			all.stream().filter(s -> w.log.events().get(s.cause()) instanceof Event.SiegeWon x && x.sacked() == sacked)
					.findFirst().ifPresent(out::add);
		}
		Set<Integer> tiers = new HashSet<>();
		all.stream().filter(s -> s.kind() == PlaceKind.VAULT && !tiers.add(s.tier())).findFirst().ifPresent(v -> {
			out.add(all.stream().filter(s -> s.kind() == PlaceKind.VAULT && s.tier() == v.tier()).findFirst()
					.orElseThrow());
			out.add(v);
		});
		return out.size() == 6 ? out : null;
	}

	/**
	 * The cause's figure times a third to twice by the site's seed: a gp for each hundred fallen,
	 * twenty for each step of prosperity when taken and a tenth of that if sacked, the treasury at
	 * the fall, twenty for each size of a vault.
	 */
	static int coin(World w, Place place) {
		Site site = w.provinces[place.province()].sites.stream().filter(s -> s.causeEvent() == place.cause())
				.findFirst().orElseThrow();
		int figure = switch (w.log.events().get(place.cause())) {
		case Event.Battle b -> b.losses() / 100;
		case Event.SiegeWon x -> site.wealth() * 20 / (x.sacked() ? 10 : 1);
		case Event.RealmFell _ -> Math.max(0, site.wealth());
		case Event.Plague _,Event.Uncovered _ -> site.tier() * 20;
		default -> 0; // a lair a power of the wild left holds no coin
		};
		return figure * new SeededDice(Objects.hash(w.seed, place.cause())).d(6) / 3;
	}

	/** The value at a dotted key ("nature.mark" is mark inside nature). */
	private static Object get(Map<?, ?> m, String key) {
		Object at = m;
		for (String part : key.split("\\.")) {
			at = ((Map<?, ?>) at).get(part);
		}
		return at;
	}
}
