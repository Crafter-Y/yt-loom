package ytloom.gradle;

import org.gradle.api.GradleException;
import ytloom.gradle.mappings.MappingsBuild;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/** {@code yt-loom.lock}: the mappings build an unpinned project resolved, so builds stay reproducible and offline-capable. */
public final class MappingsLock {
	public static final String FILE_NAME = "yt-loom.lock";
	private static final String KEY = "mappings";

	private MappingsLock() {
	}

	public static Optional<MappingsBuild> read(Path lockFile) {
		if (!Files.isRegularFile(lockFile)) return Optional.empty();
		Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(lockFile)) {
			properties.load(reader);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read " + lockFile, e);
		}
		String value = properties.getProperty(KEY);
		if (value == null) return Optional.empty();
		try {
			return Optional.of(MappingsBuild.parse(value.trim()));
		} catch (IllegalArgumentException e) {
			throw new GradleException(lockFile + ": " + e.getMessage() + "; fix it or run refreshMappings");
		}
	}

	public static void write(Path lockFile, MappingsBuild build) {
		try (Writer writer = Files.newBufferedWriter(lockFile)) {
			writer.write("# Mappings build resolved by yt-loom; update with ./gradlew refreshMappings\n");
			writer.write(KEY + "=" + build + "\n");
		} catch (IOException e) {
			throw new UncheckedIOException("Could not write " + lockFile, e);
		}
	}
}
