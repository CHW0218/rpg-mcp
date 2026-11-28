package lore.ground;

/** An army standing in a province, as seen on the ground. */
public record Band(int realm, int army, int province, int size, String leader, String doing) {
}
