package lore.strategic.kernel;

/** One realm pays another. */
public record Pay(int from, int to, int amount) implements Effect {
}
