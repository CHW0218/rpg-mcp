package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;
import static se.hirt.mcp.rpg.LoreBridgeTest.*;
import static se.hirt.mcp.rpg.LoreDeedTest.*;
import static se.hirt.mcp.rpg.TestCampaigns.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lore.bridge.Worlds;
import lore.ground.Ground;
import lore.strategic.model.CompanyState;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.shared.CompanyRoster;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Relations;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import lore.strategic.war.WarEffort;
import org.junit.jupiter.api.Test;
import se.hirt.mcp.rpg.protocol.Ref;

/** Code design wants, section 6: one table of wants, read as work, talk, approach and bargain. */
class LoreWantsTest {
	static final String SUSPICIOUS = "does not deal with strangers: the band must be known to their realm",
			TRUSTING = "takes a stranger's word", PROUD = "does not raise an offer once made",
			GRASPING = "offers less than the going rate", OPEN = "pays a little over",
			UNFORGIVING = "does not forgive a broken bargain", PATIENT = "lets a slight pass once";

	/**
	 * Towns of sound realms with a trouble of bandits or beasts: a light one under a suspicious
	 * reeve, one under a trusting reeve, any under a proud one; and two, one heavy, in a realm of
	 * small income.
	 */
	record Reeves(World w, Province suspicious, Province trusting, Province proud, Province twice) {
	}

	static final class Found {
		static final LoreBridgeTest.Found<Reeves> IT = find("reeves of three tempers with troubles", 24, w -> {
			Province s = town(w, 1, r -> r.contains(SUSPICIOUS) && !r.contains(TRUSTING)),
					t = town(w, 1, r -> r.contains(TRUSTING) && !r.contains(SUSPICIOUS)),
					p = town(w, 0, r -> r.contains(PROUD)), two = town(w, 2, r -> true);
			return s == null || t == null || p == null || two == null ? null : new Reeves(w, s, t, p, two);
		});
	}

	@Test
	void eachRuleGivesItsHolderTheWantWhereItsConditionHoldsAndNoneElsewhere() throws Exception {
		try (Engine engine = engine(tempDb("lore-wants-rules"))) {
			String campaign = at(engine, Found.IT.it().suspicious());
			World w = Found.IT.world();
			int[][] days = Worlds.roads(w);
			for (Province p : w.provinces) {
				Realm r = w.realm(p.owner);
				if (p.wild() || r == null) {
					continue;
				}
				Map<String, Integer> shown = new TreeMap<>();
				List<Map<String, Object>> panels = new java.util.ArrayList<>(
						List.of(view(engine, campaign, Map.of("of", "person", "role", "reeve", "place", p.name))));
				if (p.fort > 0 || Ground.bands(w, p.id).stream().anyMatch(b -> b.realm() == p.owner)) {
					panels.add(view(engine, campaign, Map.of("of", "person", "role", "captain", "place", p.name)));
				}
				boolean seat = r.capital == p.id && r.kind.landed()
						&& w.armies.stream().noneMatch(a -> a.leader == r.ruler);
				if (seat) {
					panels.add(view(engine, campaign, Map.of("of", "person", "who", "person:" + r.ruler)));
				}
				panels.forEach(panel -> ((List<?>) panel.get("wants")).stream().map(x -> (Map<?, ?>) x).forEach(x -> {
					shown.put((String) x.get("id"), (Integer) x.get("weight"));
					// An idle company within six road days of a trouble or lair may end it first.
					if (List.of("settle", "clear").contains(x.get("ends_by"))) {
						String id = (String) x.get("id");
						int where = id.contains("clear-p") ? Integer.parseInt(id.substring(id.indexOf("clear-p") + 7))
								: p.id;
						List<String> others = w.living(RealmKind.COMPANY).stream()
								.filter(c -> c.company.state == CompanyState.IDLE && CompanyRoster.army(w, c) != null
										&& days[CompanyRoster.army(w, c).province][where] <= 6)
								.map(c -> c.name + ", idle " + days[CompanyRoster.army(w, c).province][where]
										+ " days away")
								.toList();
						assertEquals(others.isEmpty() ? null : others, x.get("others"), id);
					}
				}));
				// Word to carry is the reeve's of a town not its realm's seat, about a trouble of its own.
				shown.keySet().removeIf(id -> id.startsWith("word:p" + p.id + ":tell-e") && shown.get(id) == 2
						&& r.capital != p.id && !Troubles.of(p).isEmpty());
				assertEquals(expected(w, p, seat), shown, p.name);
			}
		}
	}

	@Test
	void aTownWithARichNeighbourHasWorkWithinThreeDaysOnTenSeeds() throws Exception {
		try (Engine engine = engine(tempDb("lore-wants-peace"))) {
			for (long seed = 1; seed <= 10; seed++) {
				String campaign = campaign(engine, seed, null);
				// The first month is December: merchants send no goods in winter.
				advanceMonths(engine, campaign, 3);
				long cid = Ref.id(campaign, Ref.CAMPAIGN);
				World w = Worlds.world(engine.db(), cid);
				for (Province p : w.provinces) {
					if (p.wild()) {
						continue;
					}
					List<Map<String, Object>> leads = Worlds.leads(engine.db(), cid, p.id, 3);
					for (int n : p.neighbors) {
						if (p.owner != World.NONE && !w.provinces[n].wild()
								&& Math.min(p.prosperity, w.provinces[n].prosperity) >= 5) {
							assertTrue(
									leads.stream()
											.anyMatch(l -> l.get("id").equals("gain:p" + p.id + ":escort-p" + n)
													&& ((String) l.get("holder")).endsWith(", merchant of " + p.name)),
									p.name + " " + leads);
						}
					}
				}
			}
		}
	}

	@Test
	void whatAWantGivesFollowsThePurseTheNatureAndTheBandsNameAndTheNamedAreAskedFor() throws Exception {
		Province town = Found.IT.it().twice();
		Realm owner = Found.IT.world().realm(town.owner);
		List<Trouble> troubles = Troubles.of(town).stream().filter(t -> t.kind() != TroubleKind.FEUD)
				.sorted(java.util.Comparator.comparingInt(Trouble::severity)).toList();
		Trouble light = troubles.getFirst(), heavy = troubles.getLast();
		int base = 40 * (heavy.severity() + 1);
		try (Engine engine = engine(tempDb("lore-wants-gives"))) {
			String campaign = at(engine, town);
			List<String> rules = Worlds.rules(Found.IT.world(), town.id, "reeve");
			Map<String, Object> reeve = view(engine, campaign, Map.of("of", "who", "role", "reeve"));
			String asks = reeve.get("known_as") + ", " + reeve.get("office") + " asks for the band: ";
			assertEquals(gives(Math.min(base, owner.treasury / 3), rules, 0),
					lead(engine, campaign, id(town, heavy)).get("pay"));
			assertFalse(here(engine, campaign).stream().anyMatch(l -> l.contains(" asks for the band: ")));
			go(engine, campaign, LoreBindTest.outside(engine, campaign, Found.IT.world(), town));
			act(engine, campaign, Map.of("deed", "harm", "to", id(town, light), "how", "fought"));
			assertEquals(gives(Math.min(base, owner.treasury / 3), rules, 1),
					lead(engine, campaign, id(town, heavy)).get("pay"));
			for (int left = treasury(engine, campaign, owner.name); left > 3 * owner.income; left = treasury(engine,
					campaign, owner.name)) {
				act(engine, campaign, Map.of("seen", false, "deed", "take", "by", "stealth", "to", "reeve", "coin",
						Math.min(500, left - 3 * owner.income)));
			}
			assertEquals(gives(owner.income, rules, 1), lead(engine, campaign, id(town, heavy)).get("pay"));
			act(engine, campaign, Map.of("seen", false, "deed", "take", "by", "stealth", "to", "reeve", "coin", 1));
			Map<String, Object> thin = lead(engine, campaign, id(town, heavy));
			assertEquals(List.of(gives(base / 2, rules, 1), "the town of " + town.name),
					List.of(thin.get("pay"), thin.get("from")));
			go(engine, campaign, ref(engine, campaign, "p" + town.id + "/town"));
			assertTrue(
					here(engine, campaign).stream()
							.anyMatch(l -> l.startsWith(asks) && l.endsWith("(" + id(town, heavy) + ")")),
					here(engine, campaign)::toString);
		}
	}

	/**
	 * What a want of {@code gp} from the purse gives by its holder's rules, the band known for
	 * {@code known} such deeds.
	 */
	static int gives(int gp, List<String> rules, int known) {
		double x = rules.contains(GRASPING) ? 0.8 : rules.contains(OPEN) ? 1.1 : 1;
		return Math.max(1, (int) Math.round(gp * x * (1 + 0.1 * known)));
	}

	/**
	 * What one who learns they were wronged thinks the less of the band, by their rules (kernel
	 * A3).
	 */
	static int wronged(List<String> rules) {
		return rules.contains(UNFORGIVING) ? -15 : rules.contains(PATIENT) ? -5 : -10;
	}

	/**
	 * The ids and weights section 2 gives a town's reeve, captain and, at its seat, its ruler; but
	 * word.
	 */
	private static Map<String, Integer> expected(World w, Province p, boolean seat) {
		Map<String, Integer> out = new TreeMap<>();
		Realm r = w.realm(p.owner);
		String at = ":p" + p.id + ":";
		Troubles.of(p).forEach(t -> out.put(id(p, t), t.severity() + 1));
		IntStream.concat(IntStream.of(p.id), Arrays.stream(p.neighbors)).mapToObj(n -> w.provinces[n])
				.filter(l -> l.lair() != null)
				.forEach(l -> out.put("safety" + at + "clear-p" + l.id, Math.min(5, l.lair().tier())));
		boolean rebels = w.realm(p.controller) != null && w.realm(p.controller).kind == RealmKind.REBELS;
		if (rebels || p.unrest >= 30) {
			out.put("order" + at + "watch", rebels ? 4 : p.unrest >= 50 ? 3 : 2);
		}
		if (p.fort > 0 && Ground.bands(w, p.id).stream().noneMatch(b -> b.realm() == p.owner)) {
			out.put("arms" + at + "wall", Relations.inWar(w, r.id) ? 3 : 2);
		}
		if (p.fort > 0 && p.siege != null) {
			out.put("safety" + at + "siege", 4);
		}
		if (seat) {
			List<Province> besieged = Arrays.stream(w.provinces).filter(q -> q.owner == r.id && q.siege != null)
					.toList();
			int enemy = WarEffort.outmatchedBy(w, r);
			if (enemy != World.NONE) {
				out.put("arms" + at + "service-r" + enemy, besieged.isEmpty() ? 3 : 4);
			}
			besieged.forEach(q -> out.put("safety" + at + "siege-p" + q.id, 4));
			r.claims.keySet().stream().filter(q -> w.provinces[q].owner != r.id)
					.forEach(q -> out.put("gain" + at + "stir-p" + q, w.provinces[q].unrest >= 30 ? 3 : 2));
			if (Realms.wasUneasy(r) || r.regency) {
				out.put("standing" + at + "bargain", 3);
			}
			// A relic lying in its site that the ruler would have back (stage 10, section 6).
			Worlds.relics(w).stream().filter(x -> x.claimant() == r.ruler)
					.forEach(x -> out.put("standing" + at + "bring-" + x.id(), 2));
		}
		return out;
	}

	static String id(Province p, Trouble t) {
		return (t.kind() == TroubleKind.FEUD ? "order" : "safety") + ":p" + p.id + ":settle-"
				+ t.kind().name().toLowerCase();
	}

	static Trouble light(Province p) {
		return Troubles.of(p).stream().filter(t -> t.kind() != TroubleKind.FEUD && t.severity() == 1).findFirst()
				.orElseThrow();
	}

	/**
	 * A town of a sound landed realm whose reeve's rules fit: with {@code twice} 0 any trouble of
	 * bandits or beasts, 1 a light one, 2 two of them, the heavier above the realm's income.
	 */
	private static Province town(World w, int twice, Predicate<List<String>> rules) {
		return Arrays.stream(w.provinces).filter(p -> {
			Realm r = w.realm(p.owner);
			List<Trouble> ts = Troubles.of(p).stream().filter(t -> t.kind() != TroubleKind.FEUD).toList();
			int heavy = ts.stream().mapToInt(Trouble::severity).max().orElse(0);
			return !p.wild() && r != null && r.kind.landed() && r.treasury >= 3 * Math.max(r.income, 40 * (heavy + 1))
					&& !ts.isEmpty() && (twice != 1 || ts.stream().anyMatch(t -> t.severity() == 1))
					&& (twice != 2 || ts.size() == 2 && ts.getFirst().severity() != ts.getLast().severity()
							&& r.income < 40 * (heavy + 1) && r.income > 0)
					&& rules.test(Worlds.rules(w, p.id, "reeve"))
					&& Ground.places(w, p.id).stream().anyMatch(x -> x.kind() != lore.ground.PlaceKind.TOWN);
		}).findFirst().orElse(null);
	}

	static String at(Engine engine, Province town) {
		String campaign = campaign(engine, Found.IT.seed(), town.name);
		advanceMonths(engine, campaign, Found.IT.months());
		return campaign;
	}

	static Map<String, Object> lead(Engine engine, String campaign, String id) {
		return leads(engine, campaign, 0).stream().filter(l -> id.equals(l.get("id"))).findFirst().orElseThrow();
	}

	private static List<String> here(Engine engine, String campaign) {
		return lines(LoreAnswerTest.now(tools(engine).world("VIEW", campaign, null, Map.of())).get("here"));
	}

	static long deeds(Engine engine) {
		return engine.db().read(tx -> tx.count("SELECT COUNT(*) FROM lore_deed"));
	}

	static Map<String, Object> map(Map<String, Object> m, String key, Object value) {
		var out = new java.util.LinkedHashMap<>(m);
		out.put(key, value);
		return out;
	}

	static Map<String, Object> pick(Map<String, Object> m, String ... keys) {
		var out = new TreeMap<String, Object>();
		Arrays.stream(keys).forEach(key -> out.put(key, m.get(key)));
		return out;
	}
}
