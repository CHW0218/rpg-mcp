package lore.strategic.model;

/** The key of a typed value a module attaches to a record. Ids are assigned in creation order. */
public final class ComponentKey<T> {
	private static int next;
	private final int id;
	private final Class<T> type;

	public ComponentKey(Class<T> type) {
		this.id = next++;
		this.type = type;
	}

	public int id() {
		return id;
	}

	public Class<T> type() {
		return type;
	}
}
