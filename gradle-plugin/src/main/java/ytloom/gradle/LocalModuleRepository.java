package ytloom.gradle;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * A file-based Maven repository in the project ({@code .gradle/yt-loom/repo}) that exposes the named jar as an
 * ordinary module, so IDEs show it as a library.
 */
public final class LocalModuleRepository {
	public static final String GROUP = "yt-loom";
	public static final String NAMED_MODULE = "youtube-named";

	private final Path repoRoot;

	public LocalModuleRepository(Path repoRoot) {
		this.repoRoot = repoRoot;
	}

	public Path root() {
		return repoRoot;
	}

	/** Installs the named jar; returns its dependency notation {@code yt-loom:youtube-named:<version>+<hash>}. */
	public String install(Path jar, String version, String mappingsHash) {
		String moduleVersion = version + "+" + mappingsHash;
		Path dir = repoRoot.resolve(GROUP).resolve(NAMED_MODULE).resolve(moduleVersion);
		String base = NAMED_MODULE + "-" + moduleVersion;
		try {
			Files.createDirectories(dir);
			Path target = dir.resolve(base + ".jar");
			if (!Files.isRegularFile(target) || Files.size(target) != Files.size(jar)) {
				Path tmp = Files.createTempFile(dir, base, ".tmp");
				try {
					Files.copy(jar, tmp, StandardCopyOption.REPLACE_EXISTING);
					Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
				} finally {
					Files.deleteIfExists(tmp);
				}
			}
			Path pom = dir.resolve(base + ".pom");
			if (!Files.isRegularFile(pom)) {
				Files.writeString(pom, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
						+ "<project xmlns=\"http://maven.apache.org/POM/4.0.0\">\n"
						+ "  <modelVersion>4.0.0</modelVersion>\n"
						+ "  <groupId>" + GROUP + "</groupId>\n"
						+ "  <artifactId>" + NAMED_MODULE + "</artifactId>\n"
						+ "  <version>" + moduleVersion + "</version>\n"
						+ "</project>\n");
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not install the named jar into " + repoRoot, e);
		}
		return GROUP + ":" + NAMED_MODULE + ":" + moduleVersion;
	}
}
