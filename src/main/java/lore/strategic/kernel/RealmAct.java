package lore.strategic.kernel;

import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** One strategic act a realm may take in a month (spec 7.2). */
public interface RealmAct {
	/** The act's place in spec 7.2. */
	int order();

	/** True if the realm acted. */
	boolean attempt(World w, Realm realm);
}
