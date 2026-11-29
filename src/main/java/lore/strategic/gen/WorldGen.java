package lore.strategic.gen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lore.strategic.legends.Deeds;
import lore.strategic.model.Province;
import lore.strategic.model.SeededDice;
import lore.strategic.model.Value;
import lore.strategic.model.Ways;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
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
		ways(w);
		RealmSetup.found(w);
		Ambitions.chooseAll(w);
		name(w);
		Deeds.make(w);
		w.stats.recordOwners(0, w.provinces);
		return w;
	}

	/**
	 * Each people's ways: the value its law of succession fixes, then the other honours and the
	 * scorns drawn from the rest (design stage 9, 5.1).
	 */
	private static void ways(World w) {
		for (int people = 0; people < WorldTuning.PEOPLES; people++) {
			Value fixed = WorldTuning.LAW_HONOURS[WorldTuning.LAW[people].ordinal()];
			List<Value> rest = new ArrayList<>(List.of(Value.values()));
			rest.remove(fixed);
			List<Value> honours = new ArrayList<>(List.of(fixed));
			List<Value> scorns = new ArrayList<>();
			while (honours.size() < WorldTuning.HONOURED) {
				honours.add(rest.remove(w.dice.d(rest.size()) - 1));
			}
			while (scorns.size() < WorldTuning.SCORNED) {
				scorns.add(rest.remove(w.dice.d(rest.size()) - 1));
			}
			w.ways[people] = new Ways(List.copyOf(honours), List.copyOf(scorns));
		}
	}

	/**
	 * Step 11: provinces take names from their majority people's tables, unlike those of their
	 * realm in their first letters; realms are named for their capitals.
	 */
	private static void name(World w) {
		for (Province p : w.provinces) {
			List<String> realm = Arrays.stream(w.provinces).limit(p.id)
					.filter(o -> o.owner != World.NONE && o.owner == p.owner).map(o -> o.name).toList();
			p.name = Names.unlike(w, Names.place(w, p.majority()), p.majority(), true, realm);
		}
		for (var r : w.landed()) {
			r.name = Names.landed(r.kind, w.provinces[r.capital].name);
		}
	}
}
