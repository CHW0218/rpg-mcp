package lore.bridge;

import java.util.HashMap;
import java.util.Map;
import lore.strategic.Simulation;
import lore.strategic.gen.WorldGen;
import lore.strategic.kernel.Schedule;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;

/**
 * The world rows and the worlds they give (code design stage 2, sections 1, 3 and 4). A world is
 * fully given by its seed, its years of history and the months played, so only those are stored;
 * the world is rebuilt by running the simulation and kept in memory.
 */
final class WorldStore {
	static final int HISTORY_YEARS = 200;
	/** 30 days of 1,440 minutes. */
	static final long MINUTES_PER_MONTH = 30L * 24 * 60;
	private static final System.Logger LOG = System.getLogger(WorldStore.class.getName());
	/** By campaign id. Read and written only under the engine's database lock. */
	private static final Map<Long, Cached> CACHE = new HashMap<>();

	/** A world, the schedule that runs it, and the row values it was built from. */
	private record Cached(World world, Schedule schedule, long seed, int historyYears, int months, String logHash,
			boolean drifted) {
		boolean builtFrom(Row r) {
			return seed == r.lng("seed") && historyYears == r.integer("history_years") && months == r.integer("months")
					&& logHash.equals(r.str("log_hash"));
		}
	}

	private WorldStore() {
	}

	/** The world's month at a clock value: Day 1 opens the first month after history. */
	static int month(long minutes) {
		return HISTORY_YEARS * WorldTuning.MONTHS_PER_YEAR + (int) Math.floorDiv(minutes, MINUTES_PER_MONTH);
	}

	/** The first clock minute of a world month. */
	static long firstMinute(int month) {
		return (month - HISTORY_YEARS * WorldTuning.MONTHS_PER_YEAR) * MINUTES_PER_MONTH;
	}

	/** The campaign's world, or null if it has none. */
	static World world(Tx tx, long cid) {
		Row row = row(tx, cid);
		return row == null ? null : cached(cid, row).world;
	}

	// A read cannot write: a drift seen by a read reaches the row at the next month run.
	static boolean drifted(Tx tx, long cid) {
		Row row = row(tx, cid);
		return row != null && (row.integer("drifted") == 1 || cached(cid, row).drifted);
	}

	/** Creates the world rows, or replaces them if the campaign already has a world. */
	static void create(Tx tx, long cid, long seed) {
		Cached c = build(seed, HISTORY_YEARS, 0, null);
		Row row = row(tx, cid);
		var cols = new HashMap<String, Object>(
				Map.of("seed", seed, "history_years", HISTORY_YEARS, "months", 0, "log_hash", c.logHash));
		if (row == null) {
			cols.put("campaign_id", cid);
			tx.insert("lore_world", cols);
		} else {
			cols.put("revision", row.lng("revision") + 1);
			tx.update("lore_world", row.id(), cols);
		}
		CACHE.put(cid, c);
	}

	/**
	 * Runs the world to {@code month}; returns the log size before, so the new events follow it.
	 */
	static int advanceTo(Tx tx, long cid, int month) {
		Row row = row(tx, cid);
		Cached c = cached(cid, row);
		int first = c.world.log.size();
		int months = month - (c.historyYears * WorldTuning.MONTHS_PER_YEAR - 1);
		if (months <= c.months) {
			return first;
		}
		// Removed first: if anything below throws, the next read rebuilds instead of using a world ahead of its rows.
		CACHE.remove(cid);
		for (int m = c.months; m < months; m++) {
			c.schedule.month(c.world);
		}
		String hash = c.world.log.hash();
		tx.update("lore_world", row.id(), Map.of("months", months, "log_hash", hash, "drifted",
				c.drifted || row.integer("drifted") == 1 ? 1 : 0, "revision", row.lng("revision") + 1));
		CACHE.put(cid, new Cached(c.world, c.schedule, c.seed, c.historyYears, months, hash, c.drifted));
		return first;
	}

	private static Row row(Tx tx, long cid) {
		return tx.queryOne("SELECT * FROM lore_world WHERE campaign_id = ?", cid).orElse(null);
	}

	private static Cached cached(long cid, Row row) {
		Cached c = CACHE.get(cid);
		if (c == null || !c.builtFrom(row)) {
			c = build(row.lng("seed"), row.integer("history_years"), row.integer("months"), row.str("log_hash"));
			CACHE.put(cid, c);
		}
		return c;
	}

	/** Generates the world and runs it; a stored hash that differs is reported, not hidden. */
	private static Cached build(long seed, int historyYears, int months, String storedHash) {
		World w = WorldGen.generate(seed, World.NONE);
		Schedule schedule = Simulation.schedule();
		for (int m = 0; m < historyYears * WorldTuning.MONTHS_PER_YEAR + months; m++) {
			schedule.month(w);
		}
		String hash = w.log.hash();
		boolean drifted = storedHash != null && !storedHash.equals(hash);
		if (drifted) {
			LOG.log(System.Logger.Level.WARNING, "World of seed " + seed + " no longer matches its stored log hash.");
		}
		return new Cached(w, schedule, seed, historyYears, months, storedHash == null ? hash : storedHash, drifted);
	}
}
