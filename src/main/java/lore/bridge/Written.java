package lore.bridge;

import java.util.Arrays;
import java.util.List;

/**
 * What describe writes (code design nature, section 4), in the order of its fields; one not sent is
 * null.
 */
public record Written(String looks, String voice, String sample, String past, String tie, String matter,
		String soundsAndSmells, String knownFor, String greeting, String saying, String custom, String speech) {
	List<String> values() {
		return Arrays.asList(looks, voice, sample, past, tie, matter, soundsAndSmells, knownFor, greeting, saying,
				custom, speech);
	}
}
