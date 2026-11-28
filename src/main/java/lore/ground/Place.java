package lore.ground;

/**
 * A place in a province. {@code key} is stable for the life of the world; {@code since} is the
 * month it was made; {@code cause} is the event that made it, or World.NONE.
 */
public record Place(String key, PlaceKind kind, int province, String name, int tier, int since, int cause) {
}
