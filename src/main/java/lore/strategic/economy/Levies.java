package lore.strategic.economy;

import static lore.strategic.kernel.Levies.recruit;

import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** Act 9 (spec 7.2, 17.5): recruiting. */
final class Levies {
	private Levies() {
	}

	/** Recruits toward the standing target of peace. */
	static boolean recruitForPeace(World w, Realm r) {
		return recruit(w, r, Economy.standingTarget(r));
	}
}
