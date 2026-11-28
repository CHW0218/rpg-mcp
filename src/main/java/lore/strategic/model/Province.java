package lore.strategic.model;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** A province (spec 2.2). */
public final class Province {
	public final int id;
	public final Components components = new Components();
	public final int x;
	public final int y;
	public final int[] neighbors;
	public String name = "";
	public Terrain terrain = Terrain.PLAINS;
	public int owner = World.NONE;
	/** The month of the last change of owner (design C 1.3). */
	public int ownerSince = World.NEVER;
	public int controller = World.NONE;
	public int prosperity = WorldTuning.PROSPERITY_MIN;
	public double devastation;
	public double unrest;
	public final int[] peoples = new int[WorldTuning.PEOPLES];
	public Good good = Good.GRAIN;
	public int fort;
	public final TreeSet<Integer> cores = new TreeSet<>();
	public final List<Site> sites = new ArrayList<>();
	/** The siege in progress, or null. */
	public SiegeProgress siege;
	/** Consecutive months owned and quiet: the last case of spec 17.2. */
	public int monthsAtPeace;
	/**
	 * What is left of the calm after a rising: it lowers unrest pressure and falls to 0 (spec
	 * 17.3).
	 */
	public double aftermath;
	public int yearLastPlagued = World.NEVER;
	/** The harvest is failed in every month before this one. */
	public int harvestFailedUntil = World.NEVER;

	public Province(int id, int x, int y, int[] neighbors) {
		this.id = id;
		this.x = x;
		this.y = y;
		this.neighbors = neighbors;
	}

	/** The deep wild: land of the wild people, which no realm settles and no company holds. */
	public boolean wild() {
		return majority() == WorldTuning.WILD_PEOPLE;
	}

	/**
	 * The shares are multiplied by kept, rounded down; the remainder goes to the incoming people.
	 */
	public void resettle(int incoming, double kept) {
		int left = 0;
		for (int people = 0; people < peoples.length; people++) {
			peoples[people] = (int) (peoples[people] * kept);
			left += peoples[people];
		}
		peoples[incoming] += WorldTuning.SHARE_TOTAL - left;
	}

	/** The people with the largest share (ties: lowest id). */
	public int majority() {
		int best = 0;
		for (int p = 1; p < peoples.length; p++) {
			if (peoples[p] > peoples[best]) {
				best = p;
			}
		}
		return best;
	}

	public boolean harvestFailed(int month) {
		return month < harvestFailedUntil;
	}

	public boolean occupied() {
		return controller != owner;
	}

	public void addDevastation(double delta) {
		devastation = Math.clamp(devastation + delta, 0, WorldTuning.DEVASTATION_MAX);
	}

	/** Damage that saturates: it takes its share of what is left undevastated (spec 17.2). */
	public void damage(double amount) {
		addDevastation(amount * (1 - devastation / WorldTuning.DEVASTATION_MAX));
	}

	public void addProsperity(int delta) {
		prosperity = Math.clamp(prosperity + delta, WorldTuning.PROSPERITY_MIN, terrain.cap());
	}

	/** The province's lair, or null. */
	public Site lair() {
		for (Site s : sites) {
			if (s.kind() == SiteKind.LAIR) {
				return s;
			}
		}
		return null;
	}

	/** Adds a site unless the province is full or it would be a second lair (spec 2.7). */
	public boolean addSite(Site site) {
		if (sites.size() >= WorldTuning.MAX_SITES || (site.kind() == SiteKind.LAIR && lair() != null)) {
			return false;
		}
		sites.add(site);
		return true;
	}

	/** Sets the lair's tier; a tier of zero or less removes the lair. */
	public void setLairTier(int tier) {
		Site lair = lair();
		if (lair == null) {
			return;
		}
		int at = sites.indexOf(lair);
		if (tier <= 0) {
			sites.remove(at);
		} else {
			sites.set(at, lair.withTier(tier));
		}
	}
}
