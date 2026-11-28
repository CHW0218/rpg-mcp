package lore.strategic.kernel;

/** A province passes to a new controller; its owner stays. */
public record ChangeController(int province, int controller) implements Effect {
}
