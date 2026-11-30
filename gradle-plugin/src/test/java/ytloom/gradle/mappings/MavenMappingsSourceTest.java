package ytloom.gradle.mappings;

import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MavenMappingsSourceTest {
	@TempDir
	Path tmp;

	@Test
	void fetchesBuildFromRepository() throws Exception {
		Path repo = tmp.resolve("repo");
		publish(repo, FixtureRelease.BUILD);
		Project project = ProjectBuilder.builder().build(); // own dir: Gradle keeps files locked on Windows

		ReleaseFiles files = new MavenMappingsSource(project, repo.toUri())
				.fetch(MappingsBuild.parse(FixtureRelease.BUILD), "1.0.0", List.of("1.0.0", "0.9.0"));

		assertEquals(Files.readString(FixtureRelease.resource("named-1.0.0.tiny")),
				Files.readString(new MappingsCache(tmp.resolve("cache")).unpack(files.named())));
		assertEquals(Set.of("1.0.0", "0.9.0"), files.intermediaryByVersion().keySet());
		assertEquals(MappingsBuild.parse(FixtureRelease.BUILD), files.metadata().mappings());
	}

	@Test
	void latestComparesBuildNumbersNumerically() {
		Path repo = tmp.resolve("repo");
		for (String build : List.of("1.0.0+build.9", "1.0.0+build.10", "1.1.0+build.11")) publish(repo, build);
		Project project = ProjectBuilder.builder().build();

		assertEquals("1.1.0+build.11", new MavenMappingsSource(project, repo.toUri()).latest(true).toString());
	}

	@Test
	void latestSkipsLocalBuildsWhileNumberedOnesExist() {
		Path repo = tmp.resolve("repo");
		for (String build : List.of("1.0.0+build.10", "1.1.0+build.local")) publish(repo, build);
		Project project = ProjectBuilder.builder().build();

		assertEquals("1.0.0+build.10", new MavenMappingsSource(project, repo.toUri()).latest(true).toString());
	}

	@Test
	void latestTakesALocalBuildWhenThereIsNoOther() {
		Path repo = tmp.resolve("repo");
		publish(repo, "1.1.0+build.local");
		Project project = ProjectBuilder.builder().build();

		assertEquals("1.1.0+build.local", new MavenMappingsSource(project, repo.toUri()).latest(true).toString());
	}

	@Test
	void pinnedBuildMissingFromRepositoryFails() {
		Path repo = tmp.resolve("repo");
		publish(repo, FixtureRelease.BUILD);
		Project project = ProjectBuilder.builder().build();

		GradleException e = assertThrows(GradleException.class, () -> new MavenMappingsSource(project, repo.toUri())
				.fetch(MappingsBuild.parse("1.0.0+build.4"), "1.0.0", List.of("1.0.0")));
		assertTrue(e.getMessage().contains("mappings build 1.0.0+build.4"), e.getMessage());
	}

	@Test
	void latestWithoutBuildFails() {
		Project project = ProjectBuilder.builder().build();

		GradleException e = assertThrows(GradleException.class,
				() -> new MavenMappingsSource(project, tmp.resolve("empty").toUri()).latest(true));
		assertTrue(e.getMessage().contains("No mappings release found"), e.getMessage());
	}

	private void publish(Path repo, String build) {
		MavenLayout.publish(FixtureRelease.write(tmp.resolve("assets").resolve(build), build), repo, build);
	}
}
