package ytloom.build.res;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ytloom.testing.FixtureWorld;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ApkResourcesTest {
	private static final FixtureWorld WORLD = FixtureWorld.create(Path.of("build/fixture-world"));

	private static Path aapt2() {
		assumeTrue(WORLD.androidJar() != null, "No Android SDK with platform 35 and build-tools found (ANDROID_HOME)");
		return Aapt2.locate(WORLD.androidJar());
	}

	@Test
	void readsFixtureResources(@TempDir Path tmp) {
		ApkResources res = ApkResources.read(aapt2(), WORLD.apks().get("1.0.0"), tmp.resolve("cache.txt"));

		assertTrue(res.contains("string", "app_name"));
		assertTrue(res.contains("drawable", "existing"));
		assertFalse(res.contains("string", "only_new"));
	}

	@Test
	void usesCache(@TempDir Path tmp) throws Exception {
		Path apk = Files.copy(WORLD.apks().get("1.1.0"), tmp.resolve("youtube.apk"));
		Path cache = tmp.resolve("cache.txt");
		ApkResources.read(aapt2(), apk, cache);
		Files.delete(apk);

		ApkResources cached = ApkResources.read(aapt2(), apk, cache);

		assertTrue(cached.contains("string", "only_new"));
	}
}
