package lore.strategic.kernel;

/** A person takes the throne of a KINGDOM or CITY. */
public record SetRuler(int realm, int person) implements Effect {
}
