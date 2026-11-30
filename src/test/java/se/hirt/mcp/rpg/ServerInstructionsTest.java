package se.hirt.mcp.rpg;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * Code design polish, section 5: the server's instructions are whole in their first 512 characters,
 * at most 4,096 in all, purposes rather than lists of prohibitions; the guides are reference and no
 * longer carry the turn's procedure or its prohibitions.
 */
class ServerInstructionsTest {

	@Test
	void theInstructionsAreShortWholeAtTheStartAndSayWhatTheGameIs() {
		String text = new ServerInstructions().instructions("rpg-mcp").orElseThrow();
		assertTrue(text.length() <= 4096, text.length() + " characters");
		int first = text.indexOf("\n\n");
		assertTrue(first > 0 && first <= 512, "the first paragraph ends at " + first);
		assertFalse(java.util.regex.Pattern.compile("(?i)\\bnever\\b").matcher(text).find(), text);
		for (String said : new String[] {"three questions", "five deeds", "the call returns", "write once"}) {
			assertTrue(text.contains(said), said);
		}
		String guides = ProtocolGuide.read("ALL");
		for (String gone : new String[] {"## A turn", "## Never", "Baldur", "one question per turn"}) {
			assertFalse(guides.contains(gone), gone);
		}
	}
}
