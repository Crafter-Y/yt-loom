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
	private final Runnable beforeMove;

	public LocalModuleRepository(Path repoRoot) {
		this(repoRoot, () -> { });
	}

	/** Tests only: {@code beforeMove} runs between copying the jar and moving it into place, to stage a race. */
	LocalModuleRepository(Path repoRoot, Runnable beforeMove) {
		this.repoRoot = repoRoot;
		this.beforeMove = beforeMove;
	}

	public Path root() {
		return repoRoot;
	}

	/** Installs the named jar; returns its dependency notation {@code yt-loom:youtube-named:<version>+<hash>}. */
	public String install(Path jar, String version, String mappingsHash) {
		return installModule(GROUP, NAMED_MODULE, version + "+" + mappingsHash, jar);
	}

	/**
	 * Installs {@code jar} as module {@code group:name:version} (Maven layout, {@code group} without dots); returns its
	 * dependency notation.
	 */
	public String installModule(String group, String name, String moduleVersion, Path jar) {
		Path dir = repoRoot.resolve(group.replace('.', '/')).resolve(name).resolve(moduleVersion);
		String base = name + "-" + moduleVersion;
		try {
			Files.createDirectories(dir);
			Path target = dir.resolve(base + ".jar");
			long size = Files.size(jar);
			if (!sameSize(target, size)) {
				// A leftover of another size (an interrupted copy) goes first; a jar of the right size is never replaced,
				// because the IDE or javac of a concurrent build may hold it open, and Windows refuses to replace it then.
				Files.deleteIfExists(target);
				Path tmp = Files.createTempFile(dir, base, ".tmp");
				try {
					Files.copy(jar, tmp, StandardCopyOption.REPLACE_EXISTING);
					beforeMove.run();
					placeUnlessPresent(tmp, target, existing -> sameSize(existing, size));
				} finally {
					Files.deleteIfExists(tmp);
				}
			}
			Path pom = dir.resolve(base + ".pom");
			if (!Files.isRegularFile(pom)) {
				Path tmp = Files.createTempFile(dir, base, ".pom.tmp");
				try {
					Files.writeString(tmp, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
							+ "<project xmlns=\"http://maven.apache.org/POM/4.0.0\">\n"
							+ "  <modelVersion>4.0.0</modelVersion>\n"
							+ "  <groupId>" + group + "</groupId>\n"
							+ "  <artifactId>" + name + "</artifactId>\n"
							+ "  <version>" + moduleVersion + "</version>\n"
							+ "</project>\n");
					placeUnlessPresent(tmp, pom, Files::isRegularFile);
				} finally {
					Files.deleteIfExists(tmp);
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not install " + name + " into " + repoRoot, e);
		}
		return group + ":" + name + ":" + moduleVersion;
	}

	private static boolean sameSize(Path file, long size) throws IOException {
		return Files.isRegularFile(file) && Files.size(file) == size;
	}

	private interface Check {
		boolean test(Path path) throws IOException;
	}

	/** Renames {@code tmp} to {@code target}; a concurrent install that got there first, with a good file, counts as done. */
	private static void placeUnlessPresent(Path tmp, Path target, Check good) throws IOException {
		try {
			Files.move(tmp, target);
		} catch (IOException e) {
			if (!good.test(target)) throw e;
		}
	}
}
