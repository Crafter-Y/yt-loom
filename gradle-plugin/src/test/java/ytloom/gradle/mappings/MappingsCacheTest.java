package ytloom.gradle.mappings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ytloom.testing.ReleaseAssets;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MappingsCacheTest {
	@TempDir
	Path tmp;

	@Test
	void unpacksByContentSoARebuildUnderTheSameNameIsReread() throws Exception {
		MappingsCache cache = new MappingsCache(tmp.resolve("cache"));
		Path first = cache.unpack(asset("a", "first\n"));
		Path second = cache.unpack(asset("b", "second\n"));

		assertNotEquals(first, second);
		assertEquals("first\n", Files.readString(first));
		assertEquals("second\n", Files.readString(second));
		assertEquals(first, cache.unpack(asset("c", "first\n")));
	}

	@Test
	void mergedIsOfficialFirstAndNamesKeptMembersByTheirIntermediaryName() throws Exception {
		MappingsCache cache = new MappingsCache(tmp.resolve("cache"));
		Path snapshot = asset("snapshot", Files.readString(FixtureRelease.resource("intermediary-1.0.0.tiny")));
		// Class a keeps its member k: the snapshot leaves it out, the named file still names it.
		Path named = asset("named", Files.readString(FixtureRelease.resource("named-1.0.0.tiny")) + "\tf\tI\tk\tcount\n");

		String merged = Files.readString(cache.merged(cache.unpack(named), cache.unpack(snapshot)));

		assertTrue(merged.startsWith("tiny\t2\t0\tofficial\tintermediary\tnamed\nc\ta\tClass_1\tcom/example/Player\n"), merged);
		assertTrue(merged.contains("\tm\t()V\ta\tmethod_1\tplay\n"), merged);
		assertTrue(merged.contains("\tf\tI\tk\tk\tcount\n"), merged);
	}

	private Path asset(String dir, String text) {
		return ReleaseAssets.write(tmp.resolve(dir), "1.0.0+build.1", Map.of(), Map.of("named-1.0.0", text))
				.resolve("yt-mappings-1.0.0+build.1-named-1.0.0.tiny.gz");
	}
}
