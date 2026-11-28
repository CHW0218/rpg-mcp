package lore.strategic.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Spec a.1: no file in one module's package imports another module's package. */
class ModuleBoundaryTest {
	private static final Path SOURCES = Path.of("src", "main", "java", "lore", "strategic");

	@Test
	void noModuleImportsAnother() throws IOException {
		List<String> modules = new ArrayList<>();
		for (Module m : Modules.standard()) {
			modules.add(m.name());
		}
		List<String> crossings = new ArrayList<>();
		for (String module : modules) {
			try (Stream<Path> files = Files.list(SOURCES.resolve(module))) {
				for (Path file : files.sorted().toList()) {
					for (String line : Files.readAllLines(file)) {
						for (String other : modules) {
							boolean imports = line.startsWith("import ")
									&& line.contains("lore.strategic." + other + ".");
							if (!other.equals(module) && imports) {
								crossings.add(file.getFileName() + ": " + line);
							}
						}
					}
				}
			}
		}
		assertEquals(List.of(), crossings);
	}
}
