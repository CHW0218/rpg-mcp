package lore.strategic.kernel;

import java.util.TreeMap;

/** The typed values modules attach to one record, ordered by key id. */
public final class Components {
	private final TreeMap<Integer, Object> values = new TreeMap<>();

	/** The value under the key, or null if none was set. */
	public <T> T get(ComponentKey<T> k) {
		return k.type().cast(values.get(k.id()));
	}

	public <T> void set(ComponentKey<T> k, T v) {
		values.put(k.id(), v);
	}
}
