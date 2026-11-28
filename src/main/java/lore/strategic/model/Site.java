package lore.strategic.model;

import lore.strategic.kernel.Components;

/** A site in a province (spec 2.7). Immutable; a lair's tier change replaces the record. */
public record Site(SiteKind kind, int tier, int monthCreated, int causeEvent, Components components) {
	public Site(SiteKind kind, int tier, int monthCreated, int causeEvent) {
		this(kind, tier, monthCreated, causeEvent, new Components());
	}

	public Site withTier(int newTier) {
		return new Site(kind, newTier, monthCreated, causeEvent, components);
	}
}
