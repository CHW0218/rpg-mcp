package lore.strategic.kernel;

/** A realm raises an army in a province under a leader, or under none. */
public record RaiseArmy(int realm, int size, int province, int leader) implements Effect {
}
