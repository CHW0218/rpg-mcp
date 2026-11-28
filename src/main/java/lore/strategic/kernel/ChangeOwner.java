package lore.strategic.kernel;

/** A province passes to a new owner, or to none, who also controls it. */
public record ChangeOwner(int province, int owner) implements Effect {
}
