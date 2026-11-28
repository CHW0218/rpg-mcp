package lore.strategic.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import lore.strategic.Modules;
import org.junit.jupiter.api.Test;

/** The four layers model, kernel, shared and modules: each imports only the layers to its left. */
class ModuleBoundaryTest {
	private static final Path SOURCES = Path.of("src", "main", "java", "lore", "strategic");

	@Test
	void eachLayerImportsOnlyTheLayersToItsLeft() throws IOException {
		List<String> modules = new ArrayList<>();
		for (Module m : Modules.standard()) {
			modules.add(m.name());
		}
		List<String> crossings = new ArrayList<>();
		for (String module : modules) {
			List<String> others = new ArrayList<>(modules);
			others.remove(module);
			crossings.addAll(imports(module, others));
		}
		crossings.addAll(imports("shared", modules));
		List<String> kernelMayNot = new ArrayList<>(modules);
		kernelMayNot.add("shared");
		crossings.addAll(imports("kernel", kernelMayNot));
		List<String> modelMayNot = new ArrayList<>(kernelMayNot);
		modelMayNot.add("kernel");
		crossings.addAll(imports("model", modelMayNot));
		assertEquals(List.of(), crossings);
	}

	/** The import lines of the files in a package that name one of the forbidden packages. */
	private static List<String> imports(String pkg, List<String> forbidden) throws IOException {
		List<String> out = new ArrayList<>();
		try (Stream<Path> files = Files.list(SOURCES.resolve(pkg))) {
			for (Path file : files.sorted().toList()) {
				for (String line : Files.readAllLines(file)) {
					for (String other : forbidden) {
						if (line.startsWith("import ") && line.contains("lore.strategic." + other + ".")) {
							out.add(file.getFileName() + ": " + line);
						}
					}
				}
			}
		}
		return out;
	}
}
