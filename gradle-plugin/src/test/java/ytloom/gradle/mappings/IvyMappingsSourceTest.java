package ytloom.gradle.mappings;

import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class IvyMappingsSourceTest {
	@TempDir
	Path tmp;

	@Test
	void resolvesFromFileUrl() throws Exception {
		Path releases = tmp.resolve("releases");
		FixtureRelease.copyTo(releases.resolve(FixtureRelease.BUILD));
		Project project = ProjectBuilder.builder().build(); // own dir: Gradle keeps files locked on Windows

		ReleaseFiles files = new IvyMappingsSource(project, releases.toUri())
				.fetch(MappingsBuild.parse(FixtureRelease.BUILD), List.of("1.0.0", "0.9.0"));

		assertEquals(Files.readString(releases.resolve(FixtureRelease.BUILD).resolve("yt-mappings-1.0.0+build.3-mergedv2.tiny")),
				Files.readString(files.merged()));
		assertTrue(Files.isRegularFile(files.named()));
		assertEquals(Set.of("1.0.0", "0.9.0"), files.intermediaryByVersion().keySet());
		assertEquals("1.0.0", files.metadata().compileVersion());
	}
}
