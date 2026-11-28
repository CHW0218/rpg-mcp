package lore.strategic.model;

/** Kinds of realm (spec 2.3). */
public enum RealmKind {
	KINGDOM, CITY, HORDE, COMPANY, REBELS;

	/** True for the kinds that hold and tax land. */
	public boolean landed() {
		return this == KINGDOM || this == CITY;
	}
}
