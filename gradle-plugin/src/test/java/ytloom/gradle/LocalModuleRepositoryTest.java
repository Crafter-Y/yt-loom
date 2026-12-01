package ytloom.gradle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.Closeable;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class LocalModuleRepositoryTest {
	@TempDir
	Path tmp;

	@Test
	void installsJarAndPom() throws Exception {
		Path jar = Files.write(tmp.resolve("named.jar"), new byte[]{1, 2, 3});
		String notation = new LocalModuleRepository(tmp.resolve("repo")).install(jar, "1.0.0", "abc");
		assertEquals("yt-loom:youtube-named:1.0.0+abc", notation);
		Path dir = tmp.resolve("repo/yt-loom/youtube-named/1.0.0+abc");
		assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(dir.resolve("youtube-named-1.0.0+abc.jar")));
		assertTrue(Files.readString(dir.resolve("youtube-named-1.0.0+abc.pom")).contains("<version>1.0.0+abc</version>"));
	}

	@Test
	void installsSourcesJarBesideTheJar() throws Exception {
		Path jar = Files.write(tmp.resolve("api.jar"), new byte[]{1, 2, 3});
		Path sources = Files.write(tmp.resolve("api-sources.jar"), new byte[]{4, 5});
		String notation = new LocalModuleRepository(tmp.resolve("repo")).installModule("yt-loom", "api", "0.1.0", jar, sources);
		assertEquals("yt-loom:api:0.1.0", notation);
		Path dir = tmp.resolve("repo/yt-loom/api/0.1.0");
		assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(dir.resolve("api-0.1.0.jar")));
		assertArrayEquals(new byte[]{4, 5}, Files.readAllBytes(dir.resolve("api-0.1.0-sources.jar")));
	}

	@Test
	void losingAnInstallRaceToAnOpenJarSucceeds() throws Exception {
		Path jar = Files.write(tmp.resolve("named.jar"), new byte[]{1, 2, 3});
		Path repo = tmp.resolve("repo");
		AtomicReference<Closeable> held = new AtomicReference<>();
		LocalModuleRepository racing = new LocalModuleRepository(repo, () -> {
			new LocalModuleRepository(repo).install(jar, "1.0.0", "abc");
			try {
				held.set(new RandomAccessFile(repo.resolve("yt-loom/youtube-named/1.0.0+abc/youtube-named-1.0.0+abc.jar").toFile(), "r"));
			} catch (Exception e) {
				throw new AssertionError(e);
			}
		});
		try {
			assertEquals("yt-loom:youtube-named:1.0.0+abc", racing.install(jar, "1.0.0", "abc"));
		} finally {
			if (held.get() != null) held.get().close();
		}
		try (var files = Files.list(repo.resolve("yt-loom/youtube-named/1.0.0+abc"))) {
			assertEquals(2, files.count(), "only the jar and the pom; no temp files left");
		}
	}
}
