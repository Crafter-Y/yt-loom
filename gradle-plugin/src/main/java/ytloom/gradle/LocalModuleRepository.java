package ytloom.gradle;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class LocalModuleRepository {
	public static final String GROUP = "yt-loom";
	public static final String NAMED_MODULE = "youtube-named";

	private final Path repoRoot;
	private final Runnable beforeMove;

	public LocalModuleRepository(Path repoRoot) {
		this(repoRoot, () -> { });
	}

	LocalModuleRepository(Path repoRoot, Runnable beforeMove) {
		this.repoRoot = repoRoot;
		this.beforeMove = beforeMove;
	}

	public Path root() {
		return repoRoot;
	}

	public String install(Path jar, String version, String mappingsHash) {
		return installModule(GROUP, NAMED_MODULE, version + "+" + mappingsHash, jar);
	}

	public String installModule(String group, String name, String moduleVersion, Path jar) {
		return installModule(group, name, moduleVersion, jar, null);
	}

	public String installModule(String group, String name, String moduleVersion, Path jar, Path sourcesJar) {
		Path dir = repoRoot.resolve(group.replace('.', '/')).resolve(name).resolve(moduleVersion);
		String base = name + "-" + moduleVersion;
		try {
			Files.createDirectories(dir);
			placeJar(jar, dir, base + ".jar");
			if (sourcesJar != null) placeJar(sourcesJar, dir, base + "-sources.jar");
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

	private void placeJar(Path jar, Path dir, String fileName) throws IOException {
		Path target = dir.resolve(fileName);
		long size = Files.size(jar);
		if (sameSize(target, size)) return;
		Files.deleteIfExists(target);
		Path tmp = Files.createTempFile(dir, fileName, ".tmp");
		try {
			Files.copy(jar, tmp, StandardCopyOption.REPLACE_EXISTING);
			beforeMove.run();
			placeUnlessPresent(tmp, target, existing -> sameSize(existing, size));
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	private static boolean sameSize(Path file, long size) throws IOException {
		return Files.isRegularFile(file) && Files.size(file) == size;
	}

	private interface Check {
		boolean test(Path path) throws IOException;
	}

	private static void placeUnlessPresent(Path tmp, Path target, Check good) throws IOException {
		try {
			Files.move(tmp, target);
		} catch (IOException e) {
			if (!good.test(target)) throw e;
		}
	}
}
