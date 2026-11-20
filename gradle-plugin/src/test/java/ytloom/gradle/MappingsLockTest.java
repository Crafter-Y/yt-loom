package ytloom.gradle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ytloom.gradle.mappings.MappingsBuild;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class MappingsLockTest {
	@TempDir
	Path tmp;

	@Test
	void readsBackTheWrittenBuild() throws Exception {
		Path lock = tmp.resolve("yt-loom.lock");
		assertEquals(Optional.empty(), MappingsLock.read(lock));
		MappingsLock.write(lock, MappingsBuild.parse("20.21.37+build.12"));
		assertEquals(Optional.of(MappingsBuild.parse("20.21.37+build.12")), MappingsLock.read(lock));
		assertTrue(Files.readString(lock).contains("mappings=20.21.37+build.12"), Files.readString(lock));
	}
}
