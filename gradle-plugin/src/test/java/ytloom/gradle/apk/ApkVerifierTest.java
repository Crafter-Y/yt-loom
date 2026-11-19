package ytloom.gradle.apk;

import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.Opcodes;
import ytloom.gradle.testing.FixtureApk;
import ytloom.gradle.testing.TestClasses;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ApkVerifierTest {
	@TempDir
	Path tmp;

	private Path fixtureApk(Path file) {
		return FixtureApk.create(file, Map.of("a", TestClasses.simpleClass("a", "a", Opcodes.ACC_PUBLIC)));
	}

	@Test
	void acceptsMatchingApk() {
		Path apk = fixtureApk(tmp.resolve("youtube-1.0.0.apk"));
		String md5 = new Md5Cache(tmp.resolve("cache")).md5(apk);
		assertEquals(apk, ApkVerifier.verify(tmp, "1.0.0", md5));
	}

	@Test
	void wrongChecksum() {
		Path apk = fixtureApk(tmp.resolve("youtube-1.0.0.apk"));
		String actual = new Md5Cache(tmp.resolve("cache")).md5(apk);
		String expected = "0".repeat(32);
		GradleException e = assertThrows(GradleException.class, () -> ApkVerifier.verify(tmp, "1.0.0", expected));
		assertTrue(e.getMessage().contains(actual), e.getMessage());
		assertTrue(e.getMessage().contains(expected), e.getMessage());
		assertTrue(e.getMessage().contains("1.0.0"), e.getMessage());
	}

	@Test
	void apkmirrorNameHint() {
		fixtureApk(tmp.resolve("com.google.android.youtube_1.0.0-123_apkmirror.com.apk"));
		GradleException e = assertThrows(GradleException.class, () -> ApkVerifier.verify(tmp, "1.0.0", "0".repeat(32)));
		assertTrue(e.getMessage().contains("youtube-1.0.0.apk"), e.getMessage());
		assertTrue(e.getMessage().contains("com.google.android.youtube_1.0.0-123_apkmirror.com.apk"), e.getMessage());
		assertTrue(e.getMessage().contains(tmp.toString()), e.getMessage());
	}

	@Test
	void missingWithoutCandidate() {
		GradleException e = assertThrows(GradleException.class, () -> ApkVerifier.verify(tmp, "1.0.0", "0".repeat(32)));
		assertEquals("Missing youtube-1.0.0.apk in " + tmp, e.getMessage());
	}

	@Test
	void md5CacheRecomputesAfterChange() throws Exception {
		Path file = tmp.resolve("youtube-1.0.0.apk");
		Files.write(file, new byte[]{1, 2, 3});
		Md5Cache cache = new Md5Cache(tmp.resolve("cache"));
		String first = cache.md5(file);
		Files.write(file, new byte[]{4, 5, 6});
		Files.setLastModifiedTime(file, FileTime.fromMillis(Files.getLastModifiedTime(file).toMillis() + 5000));
		String second = new Md5Cache(tmp.resolve("cache")).md5(file);
		assertNotEquals(first, second);
		assertEquals("5289df737df57326fcdd22597afb1fac", first); // md5 of 01 02 03
	}

	@Test
	void md5CacheReusesStoredSum() throws Exception {
		Path file = tmp.resolve("x.apk");
		Files.write(file, new byte[]{1, 2, 3});
		FileTime time = Files.getLastModifiedTime(file);
		Md5Cache cache = new Md5Cache(tmp.resolve("cache"));
		String first = cache.md5(file);
		// Same size and time, other content: the stored sum wins, proving no recomputation.
		Files.write(file, new byte[]{9, 9, 9});
		Files.setLastModifiedTime(file, time);
		assertEquals(first, new Md5Cache(tmp.resolve("cache")).md5(file));
	}

	@Test
	void md5CacheThatCannotBeWrittenStillHashes() throws Exception {
		Path file = tmp.resolve("x.apk");
		Files.write(file, new byte[]{1, 2, 3});
		// A non-empty directory where the cache file belongs: storing must fail, as when another build holds the file.
		Path blocked = Files.createDirectories(tmp.resolve("cache").resolve("apk-md5.properties"));
		Files.createFile(blocked.resolve("x"));
		assertEquals(Md5Cache.compute(file), new Md5Cache(tmp.resolve("cache")).md5(file));
	}
}
