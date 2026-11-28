package lore.strategic.kernel;

import lore.strategic.model.Site;

/** A site appears in a province, unless the province is full or it would be a second lair. */
public record CreateSite(int province, Site site) implements Effect {
}
