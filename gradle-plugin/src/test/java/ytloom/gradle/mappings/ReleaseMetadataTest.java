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
	void readsBuildCompileVersionAndApkSums() {
		ReleaseMetadata metadata = ReleaseMetadata.read(FixtureRelease.resourceDir().resolve("yt-mappings-1.0.0+build.3.json"));
		assertEquals(Set.of("1.0.0", "0.9.0"), metadata.apkMd5ByVersion().keySet());
		assertEquals("00000000000000000000000000000100", metadata.apkMd5ByVersion().get("1.0.0"));
		assertEquals(MappingsBuild.parse("1.0.0+build.3"), metadata.mappings());
		assertEquals("1.0.0", metadata.compileVersion());
	}

	@Test
	void unknownSchemaFails() throws Exception {
		Path json = tmp.resolve("meta.json");
		Files.writeString(json, "{\"schemaVersion\": 2, \"mappings\": \"1.0.0+build.3\", \"compileVersion\": \"1.0.0\", \"versions\": {}}");
		GradleException e = assertThrows(GradleException.class, () -> ReleaseMetadata.read(json));
		assertTrue(e.getMessage().contains(json.toString()), e.getMessage());
		assertTrue(e.getMessage().contains("2"), e.getMessage());
	}
}
