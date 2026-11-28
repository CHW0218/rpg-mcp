package lore.strategic.kernel;

import lore.strategic.model.Army;

/** An army leaves the field; a company, or a horde or rebels left with no army, goes with it. */
public record RemoveArmy(Army army) implements Effect {
}
