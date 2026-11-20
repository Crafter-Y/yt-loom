package ytloom.gradle.mappings;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LocalMappingsSourceTest {
	@TempDir
	Path tmp;

	@Test
	void fetchesFromCheckoutLayout() {
		FixtureRelease.copyTo(tmp.resolve("build/release-assets"));
		ReleaseFiles files = new LocalMappingsSource(tmp).fetch(MappingsBuild.parse(FixtureRelease.BUILD), List.of("1.0.0", "0.9.0"));
		assertTrue(Files.isRegularFile(files.merged()), files.merged().toString());
		assertTrue(Files.isRegularFile(files.named()), files.named().toString());
		assertEquals(Set.of("1.0.0", "0.9.0"), files.intermediaryByVersion().keySet());
		files.intermediaryByVersion().values().forEach(p -> assertTrue(Files.isRegularFile(p), p.toString()));
		assertEquals("1.0.0", files.metadata().compileVersion());
	}

	@Test
	void fetchesFromAssetsFolder() {
		FixtureRelease.copyTo(tmp.resolve("assets"));
		ReleaseFiles files = new LocalMappingsSource(tmp.resolve("assets")).fetch(MappingsBuild.parse(FixtureRelease.BUILD), List.of("1.0.0"));
		assertEquals(Set.of("1.0.0"), files.intermediaryByVersion().keySet());
	}

	@Test
	void versionWithoutSnapshotFailsListingAvailable() {
		FixtureRelease.copyTo(tmp.resolve("build/release-assets"));
		GradleException e = assertThrows(GradleException.class, () ->
				new LocalMappingsSource(tmp).fetch(MappingsBuild.parse(FixtureRelease.BUILD), List.of("1.0.0", "20.40.1")));
		assertTrue(e.getMessage().contains("20.40.1"), e.getMessage());
		assertTrue(e.getMessage().contains("0.9.0, 1.0.0"), e.getMessage());
	}

	@Test
	void missingAssetsTellsToBuildThem() {
		GradleException e = assertThrows(GradleException.class, () ->
				new LocalMappingsSource(tmp).fetch(MappingsBuild.parse(FixtureRelease.BUILD), List.of("1.0.0")));
		assertTrue(e.getMessage().contains("Run ./gradlew buildReleaseAssets in " + tmp), e.getMessage());
	}

	@Test
	void unpinnedUsesTheFolderBuild() {
		FixtureRelease.copyTo(tmp.resolve("build/release-assets"));
		assertEquals(MappingsBuild.parse(FixtureRelease.BUILD), new LocalMappingsSource(tmp).availableBuild());
	}
}
