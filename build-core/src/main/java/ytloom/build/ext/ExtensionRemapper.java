package ytloom.build.ext;

import net.fabricmc.tinyremapper.TinyRemapper;
import ytloom.build.mappings.VersionMappings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Remaps the extension's classes from named to one version's official names with tiny-remapper. */
public final class ExtensionRemapper {
	private ExtensionRemapper() {
	}

	/**
	 * @param namedJar   compile version's named jar, for inheritance
	 * @param androidJar platform classes, for inheritance; may be null
	 */
	public static Map<String, byte[]> remap(Map<String, byte[]> namedClasses, VersionMappings mappings, Path namedJar, Path androidJar) {
		Path input = null;
		try {
			input = Files.createTempDirectory("yt-loom-remap");
			for (Map.Entry<String, byte[]> e : namedClasses.entrySet()) {
				Path file = input.resolve(e.getKey() + ".class");
				Files.createDirectories(file.getParent());
				Files.write(file, e.getValue());
			}
			TinyRemapper remapper = TinyRemapper.newRemapper()
					.withMappings(mappings.remapperMappings())
					.ignoreConflicts(true)
					.skipLocalVariableMapping(true)
					.build();
			Map<String, byte[]> out = new TreeMap<>();
			try {
				if (androidJar != null) remapper.readClassPath(namedJar, androidJar);
				else remapper.readClassPath(namedJar);
				remapper.readInputs(input);
				remapper.apply((name, bytes) -> {
					synchronized (out) {
						out.put(name, bytes);
					}
				});
			} finally {
				remapper.finish();
			}
			return out;
		} catch (IOException e) {
			throw new UncheckedIOException("Could not remap the extension for " + mappings.version(), e);
		} finally {
			if (input != null) delete(input);
		}
	}

	private static void delete(Path dir) {
		try (Stream<Path> walk = Files.walk(dir)) {
			walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
		} catch (IOException ignored) {
			// temp folder; the OS cleans up
		}
	}
}
