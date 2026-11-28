package lore.ground;

/** Kinds of place: the town, the fort, and one per kind of site (plague villages are OTHER). */
public enum PlaceKind {
	TOWN("Town"),
	FORT("Fort"),
	RUIN("Ruins"),
	BATTLEFIELD("Battlefield"),
	FALLEN_COURT("Fallen court"),
	LAIR("Lair"),
	VAULT("Vault"),
	OTHER("Plague village");

	/** The word a place of this kind is named and described with. */
	public final String label;

	PlaceKind(String label) {
		this.label = label;
	}
}
