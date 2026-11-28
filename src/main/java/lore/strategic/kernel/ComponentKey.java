package lore.strategic.kernel;

/** The key of a typed value a module attaches to a record. Ids are assigned in creation order. */
public final class ComponentKey<T> {
	private static int next;
	private final int id;
	private final String name;
	private final Class<T> type;

	public ComponentKey(String name, Class<T> type) {
		this.id = next++;
		this.name = name;
		this.type = type;
	}

	public int id() {
		return id;
	}

	public String name() {
		return name;
	}

	public Class<T> type() {
		return type;
	}
}
