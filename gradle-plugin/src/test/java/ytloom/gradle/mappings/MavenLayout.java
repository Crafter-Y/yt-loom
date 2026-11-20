package ytloom.gradle.mappings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** Lays out a folder of release assets as yt-re publishes them: a {@code yt-mappings} Maven module version. */
public final class MavenLayout {
	private MavenLayout() {
	}

	/** Writes {@code build}'s assets from {@code assets} into the Maven repository at {@code root}. */
	public static void publish(Path assets, Path root, String build) {
		String module = MavenMappingsSource.MODULE;
		Path dir = root.resolve(MavenMappingsSource.GROUP.replace('.', '/')).resolve(module).resolve(build);
		try (Stream<Path> files = Files.list(assets)) {
			Files.createDirectories(dir);
			for (Path file : (Iterable<Path>) files::iterator) {
				String name = file.getFileName().toString();
				// intermediary-<version>.tiny is the only asset whose name does not already start with the module.
				String published = name.startsWith("intermediary-") ? module + "-" + build + "-" + name : name;
				Files.copy(file, dir.resolve(published));
			}
			Files.writeString(dir.resolve(module + "-" + build + ".pom"), String.join("\n",
					"<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
					"<project xmlns=\"http://maven.apache.org/POM/4.0.0\">",
					"  <modelVersion>4.0.0</modelVersion>",
					"  <groupId>" + MavenMappingsSource.GROUP + "</groupId>",
					"  <artifactId>" + module + "</artifactId>",
					"  <version>" + build + "</version>",
					"  <packaging>json</packaging>",
					"</project>", ""));
			writeMetadata(dir.getParent());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Lists every version folder, as maven-publish does; Gradle needs it to resolve {@code <version>+build.+}. */
	private static void writeMetadata(Path moduleDir) throws IOException {
		StringBuilder versions = new StringBuilder();
		try (Stream<Path> dirs = Files.list(moduleDir)) {
			dirs.filter(Files::isDirectory).map(d -> d.getFileName().toString()).sorted()
					.forEach(v -> versions.append("      <version>").append(v).append("</version>\n"));
		}
		Files.writeString(moduleDir.resolve("maven-metadata.xml"), String.join("\n",
				"<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
				"<metadata>",
				"  <groupId>" + MavenMappingsSource.GROUP + "</groupId>",
				"  <artifactId>" + MavenMappingsSource.MODULE + "</artifactId>",
				"  <versioning>",
				"    <versions>",
				versions + "    </versions>",
				"  </versioning>",
				"</metadata>", ""));
	}
}
