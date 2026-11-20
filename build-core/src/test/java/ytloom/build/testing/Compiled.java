package ytloom.build.testing;

import ytloom.api.CallbackInfo;
import ytloom.testing.InMemoryCompiler;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Compiles test sources against the api (and optionally the fixture named jar) into a class folder. */
public final class Compiled {
	private Compiled() {
	}

	public static Path apiClasses() {
		try {
			return Path.of(CallbackInfo.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		} catch (URISyntaxException e) {
			throw new IllegalStateException(e);
		}
	}

	public static Map<String, byte[]> classes(Map<String, String> sources, Path... extraClasspath) {
		List<Path> classpath = new ArrayList<>(List.of(apiClasses()));
		classpath.addAll(List.of(extraClasspath));
		return InMemoryCompiler.compile(sources, classpath);
	}

	/** Compiles into {@code dir} (created fresh) and returns it. */
	public static Path toDir(Path dir, Map<String, String> sources, Path... extraClasspath) {
		try {
			if (Files.exists(dir)) {
				try (var walk = Files.walk(dir)) {
					walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
				}
			}
			for (Map.Entry<String, byte[]> e : classes(sources, extraClasspath).entrySet()) {
				Path file = dir.resolve(e.getKey() + ".class");
				Files.createDirectories(file.getParent());
				Files.write(file, e.getValue());
			}
			return dir;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
