package lore.strategic.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

/** The ordered list of events. An event's id is its index. */
public final class EventLog {
	private final List<Event> events = new ArrayList<>();

	public int add(Event e) {
		events.add(e);
		return events.size() - 1;
	}

	public List<Event> events() {
		return Collections.unmodifiableList(events);
	}

	public int size() {
		return events.size();
	}

	/** SHA-256 over every event's canonical record text, one per line. */
	public String hash() {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			for (Event e : events) {
				md.update(e.toString().getBytes(StandardCharsets.UTF_8));
				md.update((byte) '\n');
			}
			return HexFormat.of().formatHex(md.digest());
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}
}
