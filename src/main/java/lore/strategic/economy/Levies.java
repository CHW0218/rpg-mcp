package lore.strategic.economy;

import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.shared.Recruiting;

/** Act 9 (spec 7.2, 17.5): recruiting. */
final class Levies {
	private Levies() {
	}

	/** Recruits toward the standing target of peace. */
	static boolean recruitForPeace(World w, Realm r) {
		return Recruiting.recruit(w, r, Economy.standingTarget(r));
	}
}
