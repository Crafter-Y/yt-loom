package ytloom.gradle.mappings;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ReleaseMetadataTest {
	@TempDir
	Path tmp;

	@Test
	void readsBuildAndApkSums() {
		ReleaseMetadata metadata = ReleaseMetadata.read(FixtureRelease.copyTo(tmp).resolve("yt-mappings-1.0.0+build.3.json"));
		assertEquals(Set.of("1.0.0", "0.9.0"), metadata.apkMd5ByVersion().keySet());
		assertEquals("00000000000000000000000000000100", metadata.apkMd5ByVersion().get("1.0.0"));
		assertEquals(MappingsBuild.parse("1.0.0+build.3"), metadata.mappings());
	}

	@Test
	void schemaOneNamesSchemaTwo() throws Exception {
		Path json = tmp.resolve("meta.json");
		Files.writeString(json, "{\"schemaVersion\": 1, \"mappings\": \"20.21.37+build.local\", \"compileVersion\": \"20.21.37\", \"versions\": {}}");
		GradleException e = assertThrows(GradleException.class, () -> ReleaseMetadata.read(json));
		assertTrue(e.getMessage().contains(json.toString()), e.getMessage());
		assertTrue(e.getMessage().contains("schemaVersion 1"), e.getMessage());
		assertTrue(e.getMessage().contains("reads schema 2"), e.getMessage());
	}
}
