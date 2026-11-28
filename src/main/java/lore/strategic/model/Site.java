package lore.strategic.model;

/**
 * A site in a province (spec 2.7). Immutable; a lair's tier change replaces the record.
 * {@code wealth} is what its cause had and the log lacks (code design nature, section 3): a fallen
 * court's treasury at the fall, a ruin's prosperity when taken; zero otherwise.
 */
public record Site(SiteKind kind, int tier, int monthCreated, int causeEvent, int wealth, Components components) {
	public Site(SiteKind kind, int tier, int monthCreated, int causeEvent) {
		this(kind, tier, monthCreated, causeEvent, 0);
	}

	public Site(SiteKind kind, int tier, int monthCreated, int causeEvent, int wealth) {
		this(kind, tier, monthCreated, causeEvent, wealth, new Components());
	}

	public Site withTier(int newTier) {
		return new Site(kind, newTier, monthCreated, causeEvent, wealth, components);
	}
}
