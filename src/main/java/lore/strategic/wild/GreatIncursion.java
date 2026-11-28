package lore.strategic.wild;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.World;

/** The Great Incursion (spec 11.9), a test option. */
final class GreatIncursion {
	private GreatIncursion() {
	}

	/**
	 * In the crisis year, three hordes of 8000 + 1000 x d6 appear where the land is most
	 * devastated.
	 */
	static void yearly(World w) {
		if (w.crisisYear != w.year()) {
			return;
		}
		w.log(new Event.GreatIncursion(w.now()));
		for (Province p : landings(w)) {
			int size = WildTuning.CRISIS_BASE_SIZE + WildTuning.CRISIS_SIZE_STEP * w.dice.d(WildTuning.CRISIS_SIZE_DIE);
			Hordes.appear(w, p, size, WildTuning.CRISIS_MIL);
		}
	}

	/**
	 * The three unowned provinces with the highest devastation (ties: lowest id); owned ones fill
	 * any shortfall.
	 */
	private static List<Province> landings(World w) {
		Comparator<Province> worstFirst = Comparator.<Province> comparingDouble(p -> -p.devastation)
				.thenComparingInt(p -> p.id);
		List<Province> unowned = new ArrayList<>();
		List<Province> owned = new ArrayList<>();
		for (Province p : w.provinces) {
			(p.owner == World.NONE ? unowned : owned).add(p);
		}
		unowned.sort(worstFirst);
		owned.sort(worstFirst);
		unowned.addAll(owned);
		return unowned.subList(0, Math.min(WildTuning.CRISIS_HORDES, unowned.size()));
	}
}
