package ytloom.gradle.mappings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** The fixture release {@code 1.0.0+build.3} (versions 1.0.0 and 0.9.0) from test resources. */
final class FixtureRelease {
	static final String BUILD = "1.0.0+build.3";

	private FixtureRelease() {
	}

	static Path resourceDir() {
		try {
			return Path.of(FixtureRelease.class.getResource("/release/yt-mappings-1.0.0+build.3.json").toURI()).getParent();
		} catch (URISyntaxException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Copies the release assets into {@code target}. */
	static Path copyTo(Path target) {
		try (Stream<Path> files = Files.list(resourceDir())) {
			Files.createDirectories(target);
			for (Path file : (Iterable<Path>) files::iterator) {
				Files.copy(file, target.resolve(file.getFileName().toString()));
			}
			return target;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
