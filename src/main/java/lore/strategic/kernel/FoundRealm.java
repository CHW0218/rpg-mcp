package lore.strategic.kernel;

import lore.strategic.model.RealmKind;

/**
 * Rebels or a company found a KINGDOM or CITY on a province; the new realm is the last one created.
 */
public record FoundRealm(RealmKind kind, int province, int founders, int stability, int treasury) implements Effect {
}
