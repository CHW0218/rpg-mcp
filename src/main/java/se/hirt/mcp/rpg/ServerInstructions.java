package se.hirt.mcp.rpg;

import io.quarkiverse.mcp.server.InitialResponseInfo;
import jakarta.inject.Singleton;
import java.util.Optional;

/**
 * The server's own instructions, sent at initialisation (code design polish, section 5): what the
 * game is, who decides what and why, how to start. The guides are reference, fetched by topic.
 */
@Singleton
public class ServerInstructions implements InitialResponseInfo {
	static final String PATH = "protocol/instructions.md";

	@Override
	public Optional<String> instructions(String serverName) {
		return Optional.of(RpgResources.classpath(PATH).strip());
	}
}
