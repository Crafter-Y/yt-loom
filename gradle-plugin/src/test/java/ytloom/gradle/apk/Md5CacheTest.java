package ytloom.gradle.apk;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.*;

class Md5CacheTest {
	@TempDir
	Path tmp;

	@Test
	void changedFileIsHashedAgain() throws Exception {
		Path file = Files.write(tmp.resolve("x.apk"), new byte[]{1, 2, 3});
		assertEquals("5289df737df57326fcdd22597afb1fac", new Md5Cache(tmp.resolve("cache")).md5(file));
		Files.write(file, new byte[]{4, 5, 6});
		Files.setLastModifiedTime(file, FileTime.fromMillis(Files.getLastModifiedTime(file).toMillis() + 5000));
		assertEquals(Md5Cache.compute(file), new Md5Cache(tmp.resolve("cache")).md5(file));
	}

	@Test
	void unchangedFileIsNotHashedAgain() throws Exception {
		Path file = Files.write(tmp.resolve("x.apk"), new byte[]{1, 2, 3});
		FileTime time = Files.getLastModifiedTime(file);
		String first = new Md5Cache(tmp.resolve("cache")).md5(file);
		// Same size and time, other content: the stored sum wins, proving no recomputation.
		Files.write(file, new byte[]{9, 9, 9});
		Files.setLastModifiedTime(file, time);
		assertEquals(first, new Md5Cache(tmp.resolve("cache")).md5(file));
	}

	@Test
	void cacheThatCannotBeWrittenStillHashes() throws Exception {
		Path file = Files.write(tmp.resolve("x.apk"), new byte[]{1, 2, 3});
		// A non-empty directory where the cache file belongs: storing fails, as when another build holds the file.
		Path blocked = Files.createDirectories(tmp.resolve("cache").resolve("apk-md5.properties"));
		Files.createFile(blocked.resolve("x"));
		assertEquals(Md5Cache.compute(file), new Md5Cache(tmp.resolve("cache")).md5(file));
	}
}
