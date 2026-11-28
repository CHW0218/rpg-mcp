package lore.strategic.troubles;

import lore.strategic.model.TroubleKind;

/** A trouble standing in a province since a month; severity 1 to 3. */
public record Trouble(TroubleKind kind, int since, int severity) {
}
