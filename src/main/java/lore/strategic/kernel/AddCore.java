package lore.strategic.kernel;

/** A realm gains a core on a province. */
public record AddCore(int province, int realm) implements Effect {
}
