package lore.strategic.shared;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.Rounding;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;

/** Recruiting at the capital (spec 7.2 act 9, 17.5). */
public final class Recruiting {
	private Recruiting() {
	}

	/**
	 * Raises round250(min(need, manpower, 250 x treasury, 25% of max manpower)) at the capital,
	 * into the largest army there or a new one, at 1 coin per 250 men. Returns false if fewer than
	 * 250 men can be raised.
	 */
	public static boolean recruit(World w, Realm r, int target) {
		if (r.capital == World.NONE) {
			return false;
		}
		long need = (long) target - Armies.total(w, r.id);
		long affordable = (long) WorldTuning.MEN_PER_COIN * r.treasury;
		long atOnce = (long) (WorldTuning.RECRUIT_MAX_SHARE * r.maxManpower);
		int men = Rounding.round250(Math.min(Math.min(need, atOnce), Math.min(r.manpower, affordable)));
		if (men < WorldTuning.ROUND_UNIT) {
			return false;
		}
		List<Army> atCapital = new ArrayList<>();
		for (Army a : w.armiesAt(r.capital)) {
			if (a.realm == r.id) {
				atCapital.add(a);
			}
		}
		Army army = Armies.largest(atCapital);
		if (army == null) {
			Changes.raiseArmy(w, r.id, men, r.capital, World.NONE);
		} else {
			army.size += men;
		}
		r.manpower -= men;
		r.treasury -= men / WorldTuning.MEN_PER_COIN;
		w.log(new Event.Recruited(w.now(), r.id, men));
		return true;
	}
}
