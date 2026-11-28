package ytloom.gradle.jar;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.Opcodes;
import ytloom.testing.FixtureApk;
import ytloom.gradle.testing.TestClasses;
import ytre.namedjar.NamedJar;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class NamedJarCacheTest {
	private static final String MD5 = "0123456789abcdef0123456789abcdef";

	@TempDir
	Path tmp;

	private Path apk() {
		return FixtureApk.create(tmp.resolve("youtube-1.0.0.apk"),
				Map.of("a", TestClasses.simpleClass("a", "a", Opcodes.ACC_PRIVATE)));
	}

	private static Path merged() throws URISyntaxException {
		return Path.of(NamedJarCacheTest.class.getResource("/release/yt-mappings-1.0.0+build.3-mergedv2.tiny").toURI());
	}

	private Path entry() throws URISyntaxException {
		return tmp.resolve("cache/1.0.0").resolve(MD5 + "-" + NamedJarCache.mappingsHash(merged()) + "-p" + Publicizer.FORMAT);
	}

	private static void realBuild(Path apk, Path mappings, Path out) throws IOException {
		NamedJar.build(apk, mappings, "official", "named", out);
	}

	private static void assertValidJar(Path jar) throws Exception {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			assertNotNull(zip.getEntry("com/example/Player.class"), "Player missing in " + jar);
		}
	}

	private static List<String> fileNames(Path dir) throws IOException {
		try (var files = Files.list(dir)) {
			return files.map(p -> p.getFileName().toString()).sorted().toList();
		}
	}

	@Test
	void buildsOnceIntoTheEntryOfApkAndMappings() throws Exception {
		AtomicInteger builds = new AtomicInteger();
		NamedJarCache cache = new NamedJarCache(tmp.resolve("cache"), m -> { }, (apk, mappings, out) -> {
			builds.incrementAndGet();
			realBuild(apk, mappings, out);
		});
		Path apk = apk();

		Path first = cache.get("1.0.0", MD5, apk, merged());
		Path second = cache.get("1.0.0", MD5, apk, merged());

		assertEquals(entry().resolve("youtube-1.0.0-named.jar"), first);
		assertEquals(first, second);
		assertEquals(1, builds.get());
		assertValidJar(first);
	}

	@Test
	void otherMappingsGetAnotherEntry() throws Exception {
		Path apk = apk();
		NamedJarCache cache = new NamedJarCache(tmp.resolve("cache"));
		Path first = cache.get("1.0.0", MD5, apk, merged());

		Path changed = tmp.resolve("changed-mergedv2.tiny");
		Files.writeString(changed, Files.readString(merged()).replace("play", "start"));
		Path second = cache.get("1.0.0", MD5, apk, changed);
		assertNotEquals(first.getParent(), second.getParent());
	}

	@Test
	void concurrentBuildsAgree() throws Exception {
		Path apk = apk();
		Path merged = merged();
		CyclicBarrier barrier = new CyclicBarrier(2);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<Path>> results = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				// Separate instances, as two Gradle daemons would have.
				NamedJarCache cache = new NamedJarCache(tmp.resolve("cache"));
				results.add(pool.submit((Callable<Path>) () -> {
					barrier.await();
					return cache.get("1.0.0", MD5, apk, merged);
				}));
			}
			Path a = results.get(0).get();
			Path b = results.get(1).get();
			assertEquals(a, b);
			assertValidJar(a);
		} finally {
			pool.shutdown();
		}
		assertEquals(List.of("youtube-1.0.0-named.jar"), fileNames(entry()));
	}

	@Test
	void leftoverTempIsNotACacheHit() throws Exception {
		Files.createDirectories(entry());
		Path leftover = Files.createFile(entry().resolve("youtube-1.0.0-named.jar.12345.tmp"));

		Path jar = new NamedJarCache(tmp.resolve("cache")).get("1.0.0", MD5, apk(), merged());
		assertNotEquals(leftover, jar);
		assertValidJar(jar);
	}

	@Test
	void deletesStaleTempsButKeepsRecentOnes() throws Exception {
		FileTime twoHoursAgo = FileTime.fromMillis(System.currentTimeMillis() - 2 * 3600_000L);
		Path staleFile = Files.createFile(Files.createDirectories(entry()).resolve("youtube-1.0.0-named.jar.1.tmp"));
		Files.setLastModifiedTime(staleFile, twoHoursAgo);
		Path staleFolder = Files.createDirectories(entry().resolve("abc.tmp"));
		Files.createFile(staleFolder.resolve("dex2jar-1.jar"));
		Files.setLastModifiedTime(staleFolder, twoHoursAgo);
		Path recent = Files.createFile(entry().resolve("youtube-1.0.0-named.jar.2.tmp"));

		new NamedJarCache(tmp.resolve("cache")).get("1.0.0", MD5, apk(), merged());
		assertFalse(Files.exists(staleFile), "stale temp file kept");
		assertFalse(Files.exists(staleFolder), "a killed build's temp folder kept");
		assertTrue(Files.exists(recent), "a temp younger than an hour may belong to a running build");
	}

	@Test
	void libraryIntermediatesStayOutOfTheEntry() throws Exception {
		// yt-re's NamedJar keeps intermediate jars next to its output; a cancelled build must not strand them in the entry.
		NamedJarCache cache = new NamedJarCache(tmp.resolve("cache"), m -> { }, (apk, mappings, out) -> {
			Files.createFile(out.resolveSibling("dex2jar-123.jar"));
			realBuild(apk, mappings, out);
		});
		Path jar = cache.get("1.0.0", MD5, apk(), merged());
		assertEquals(List.of("youtube-1.0.0-named.jar"), fileNames(jar.getParent()));
	}

	@Test
	void libraryFailureSurfacesItsMessage() throws Exception {
		NamedJarCache cache = new NamedJarCache(tmp.resolve("cache"), m -> { }, (apk, mappings, out) -> {
			throw new IOException("dex conversion failed");
		});
		IllegalStateException e = assertThrows(IllegalStateException.class, () -> cache.get("1.0.0", MD5, apk(), merged()));
		assertTrue(e.getMessage().contains("dex conversion failed"), e.getMessage());
	}

	@Test
	void outOfMemoryNamesTheHeapSetting() throws Exception {
		NamedJarCache cache = new NamedJarCache(tmp.resolve("cache"), m -> { }, (apk, mappings, out) -> {
			throw new OutOfMemoryError("Java heap space");
		});
		IllegalStateException e = assertThrows(IllegalStateException.class, () -> cache.get("1.0.0", MD5, apk(), merged()));
		assertTrue(e.getMessage().contains("org.gradle.jvmargs=-Xmx2G"), e.getMessage());
	}
}
