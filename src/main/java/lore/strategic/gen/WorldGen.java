package lore.strategic.gen;

import lore.strategic.model.Province;
import lore.strategic.model.SeededDice;
import lore.strategic.model.World;
import lore.strategic.shared.Ambitions;
import lore.strategic.shared.Names;

/** World generation (spec 3): the steps in order, each in its own class. */
public final class WorldGen {
	private WorldGen() {
	}

	/**
	 * Generates the world for a seed. {@code crisisYear} is the Great Incursion's year, or
	 * World.NONE.
	 */
	public static World generate(long seed, int crisisYear) {
		World w = new World(seed, new SeededDice(seed), crisisYear);
		Landscape.shape(w);
		Homelands.settle(w);
		RealmSetup.found(w);
		Ambitions.chooseAll(w);
		name(w);
		w.stats.recordOwners(0, w.provinces);
		return w;
	}

	/**
	 * Step 11: provinces take names from their majority people's tables; realms are named for their
	 * capitals.
	 */
	private static void name(World w) {
		for (Province p : w.provinces) {
			p.name = Names.place(w, p.majority());
		}
		for (var r : w.landed()) {
			r.name = Names.landed(r.kind, w.provinces[r.capital].name);
		}
	}
}
