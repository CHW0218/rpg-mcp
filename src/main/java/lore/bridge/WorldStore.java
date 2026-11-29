package lore.bridge;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.ground.Ground;
import lore.strategic.Simulation;
import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.Event;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import se.hirt.mcp.rpg.ledger.LedgerService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.session.Calendar;

/**
 * The world rows and the worlds they give (code design stage 2, sections 1, 3 and 4). A world is
 * fully given by its seed, its years of history and the months played, so only those are stored;
 * the world is rebuilt by running the simulation and kept in memory.
 */
final class WorldStore {
	static final int HISTORY_YEARS = 200;
	/** 30 days of 1,440 minutes. */
	static final int DAYS_PER_MONTH = 30, MINUTES_PER_DAY = 24 * 60;
	static final long MINUTES_PER_MONTH = (long) DAYS_PER_MONTH * MINUTES_PER_DAY;
	private static final System.Logger LOG = System.getLogger(WorldStore.class.getName());
	/** By campaign id. Read and written only under the engine's database lock. */
	private static final Map<Long, Cached> CACHE = new HashMap<>();

	/**
	 * A world, the schedule that runs it, its road days, and the row values it was built from. The
	 * revision changes with every deed, so a rewound deed is seen.
	 */
	private record Cached(World world, Schedule schedule, int[][] days, Ledger ledger, long seed, int historyYears,
			int months, String logHash, long revision, boolean drifted) {
		boolean builtFrom(Row r) {
			return seed == r.lng("seed") && historyYears == r.integer("history_years") && months == r.integer("months")
					&& logHash.equals(r.str("log_hash")) && revision == r.lng("revision");
		}

		Cached with(int newMonths, String newHash, long newRevision) {
			return new Cached(world, schedule, days, ledger, seed, historyYears, newMonths, newHash, newRevision,
					drifted);
		}
	}

	private WorldStore() {
	}

	/**
	 * The world's month at a clock value: Day 1 falls in the last month of history, the one the
	 * summary describes, and the next month runs when the clock crosses its end.
	 */
	static int month(long minutes) {
		return HISTORY_YEARS * WorldTuning.MONTHS_PER_YEAR - 1 + (int) Math.floorDiv(minutes, MINUTES_PER_MONTH);
	}

	/**
	 * The first minute of an event's day: a deed's own day, else the event's id mod 30 (code design
	 * stage 3, section 1).
	 */
	static long eventMinute(Event e, int id) {
		return minute(e.month(), e instanceof Event.Deed d ? d.day() : id % DAYS_PER_MONTH);
	}

	/** The first minute of a day of a world month. */
	static long minute(int month, int day) {
		return (month - month(0)) * MINUTES_PER_MONTH + (long) day * MINUTES_PER_DAY;
	}

	/** The campaign's world, or null if it has none. */
	static World world(Tx tx, long cid) {
		Row row = row(tx, cid);
		if (row == null) {
			return null;
		}
		World w = cached(tx, cid, row).world;
		Dates.know(w, Calendar.forCampaign(tx, cid));
		return w;
	}

	/** The campaign's world; not found if it has none. */
	static World require(Tx tx, long cid) {
		World w = world(tx, cid);
		if (w == null) {
			throw RpgException.notFound("A world for campaign:" + cid);
		}
		return w;
	}

	/** What is so and since when in the campaign's world, which must exist. */
	static Ledger ledger(Tx tx, long cid) {
		return cached(tx, cid, row(tx, cid)).ledger;
	}

	/** Road days between every two provinces of the campaign's world, which must exist. */
	static int[][] days(Tx tx, long cid) {
		return cached(tx, cid, row(tx, cid)).days;
	}

	// A read cannot write: a drift seen by a read reaches the row at the next month run.
	static boolean drifted(Tx tx, long cid) {
		Row row = row(tx, cid);
		return row != null && (row.integer("drifted") == 1 || cached(tx, cid, row).drifted);
	}

	/** Creates the world rows, or replaces them if the campaign already has a world. */
	static void create(Tx tx, long cid, long seed) {
		Row row = row(tx, cid);
		long revision = row == null ? 0 : row.lng("revision") + 1;
		Cached c = build(seed, HISTORY_YEARS, 0, null, revision, List.of());
		var cols = new HashMap<String, Object>(Map.of("seed", seed, "history_years", HISTORY_YEARS, "months", 0,
				"log_hash", c.logHash, "revision", revision));
		if (row == null) {
			cols.put("campaign_id", cid);
			tx.insert("lore_world", cols);
		} else {
			tx.update("lore_world", row.id(), cols);
		}
		CACHE.put(cid, c);
	}

	/**
	 * Runs the world to {@code month}; returns the log size before, so the new events follow it.
	 */
	static int advanceTo(Tx tx, long cid, int month) {
		Row row = row(tx, cid);
		Cached c = cached(tx, cid, row);
		int first = c.world.log.size();
		int months = month - (c.historyYears * WorldTuning.MONTHS_PER_YEAR - 1);
		if (months <= c.months) {
			return first;
		}
		// Removed first: if anything below throws, the next read rebuilds instead of using a world ahead of its rows.
		CACHE.remove(cid);
		for (int m = c.months; m < months; m++) {
			int before = c.world.log.size();
			c.schedule.month(c.world);
			c.ledger.month(c.world, before);
		}
		String hash = c.world.log.hash();
		long revision = row.lng("revision") + 1;
		tx.update("lore_world", row.id(), Map.of("months", months, "log_hash", hash, "drifted",
				c.drifted || row.integer("drifted") == 1 ? 1 : 0, "revision", revision));
		CACHE.put(cid, c.with(months, hash, revision));
		return first;
	}

	/**
	 * Applies a deed to the world in its current month and writes its row (code design stage 3,
	 * section 3); returns the event it logged, or NONE.
	 */
	static int act(Tx tx, long cid, Deeds.Deed deed) {
		Row row = row(tx, cid);
		Cached c = cached(tx, cid, row);
		CACHE.remove(cid);
		int event = Deeds.apply(c.world, deed);
		c.ledger.deed(c.world, deed, event);
		write(tx, cid, deed);
		String hash = c.world.log.hash();
		long revision = row.lng("revision") + 1;
		tx.update("lore_world", row.id(), Map.of("log_hash", hash, "revision", revision));
		CACHE.put(cid, c.with(c.months, hash, revision));
		if (event != World.NONE) {
			// The deed in the engine's own memory (code design kernel, A0), as its doer knows it.
			long pc = Kernel.pc(tx, cid).id();
			LedgerService.append(tx, cid,
					new LedgerService.EventSpec("WORLD_DEED", Dates.line(c.world, c.world.log.events().get(event)),
							List.of(pc), deed.band() ? "NOTABLE" : "MINOR", "PARTY_KNOWN", "MECHANICAL_CONSEQUENCE",
							null, tx.get("character", pc).lng("location_id"), null, Map.of("world_event", event)));
		}
		return event;
	}

	/** A deed's row; Deeds.rows reads it back. */
	private static void write(Tx tx, long cid, Deeds.Deed d) {
		long seq = tx.count("SELECT COUNT(*) FROM lore_deed WHERE campaign_id = ? AND month = ?", cid, d.month()) + 1;
		var payload = new LinkedHashMap<String, Object>(
				Map.of("day", d.day(), "coin", d.coin(), "amount", d.amount(), "place", d.place(), "realm", d.realm(),
						"standing", d.standing(), "who", d.who(), "seen", d.seen().name()));
		payload.put("doer", d.doer());
		payload.put("to", d.to());
		payload.put("what", d.what());
		payload.put("how", d.how());
		payload.put("text", d.text());
		tx.insert("lore_deed", Map.of("campaign_id", cid, "month", d.month(), "seq", seq, "kind", d.kind().name(),
				"payload_json", Json.write(payload)));
	}

	/** Drops the campaign's world; the next use rebuilds it from its rows. */
	static void forget(long cid) {
		CACHE.remove(cid);
	}

	private static Row row(Tx tx, long cid) {
		return tx.queryOne("SELECT * FROM lore_world WHERE campaign_id = ?", cid).orElse(null);
	}

	private static Cached cached(Tx tx, long cid, Row row) {
		Cached c = CACHE.get(cid);
		if (c == null || !c.builtFrom(row)) {
			c = build(row.lng("seed"), row.integer("history_years"), row.integer("months"), row.str("log_hash"),
					row.lng("revision"), Deeds.rows(tx, cid));
			CACHE.put(cid, c);
		}
		return c;
	}

	/**
	 * Generates the world and runs it, applying each month's deeds once the month has run; a stored
	 * hash that differs is reported, not hidden.
	 */
	private static Cached build(
		long seed, int historyYears, int months, String storedHash, long revision, List<Deeds.Deed> deeds) {
		World w = WorldGen.generate(seed, World.NONE);
		Schedule schedule = Simulation.schedule();
		Ledger ledger = new Ledger();
		int next = 0, history = historyYears * WorldTuning.MONTHS_PER_YEAR;
		boolean unfit = false;
		for (int m = 0; m < history + months; m++) {
			int before = w.log.size();
			schedule.month(w);
			if (m == history - 1) {
				ledger.base(w);
			} else if (m >= history) {
				ledger.month(w, before);
			}
			for (; next < deeds.size() && deeds.get(next).month() == w.month; next++) {
				try {
					int event = Deeds.apply(w, deeds.get(next));
					ledger.deed(w, deeds.get(next), event);
				} catch (RuntimeException e) {
					unfit = true; // the rules changed under this campaign: the deed no longer fits its world
				}
			}
		}
		String hash = w.log.hash();
		boolean drifted = unfit || (storedHash != null && !storedHash.equals(hash));
		if (drifted) {
			LOG.log(System.Logger.Level.WARNING, "World of seed " + seed + " no longer matches its stored log hash.");
		}
		// Road days without the season: news arrives by them the same whatever month the world is rebuilt in.
		return new Cached(w, schedule, Ground.days(w), ledger, seed, historyYears, months,
				storedHash == null ? hash : storedHash, revision, drifted);
	}
}
