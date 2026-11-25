package ytloom.gradle;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PluginFunctionalTest {
	private static String localBlock(String build) {
		return "\tapkDir = file('apks')\n"
				+ "\tversions = ['0.9.0', '1.0.0']\n"
				+ "\tmappings = '" + build + "'\n"
				+ "\tmappingsSource = file('releases/" + build + "')";
	}

	/** Mappings from the project's Maven repository {@code maven/}, which {@link FunctionalProject#publishRelease} fills. */
	private static String remoteBlock(FunctionalProject p) {
		return "\tapkDir = file('apks')\n\tversions = ['0.9.0', '1.0.0']\n\tmappingsRepository = '" + p.maven.toUri() + "'";
	}

	@Test
	void compilesAgainstPublicizedNamedJarAndAndroid() {
		FunctionalProject p = FunctionalProject.create("compiles");
		p.writeRelease("1.0.0+build.3", "");
		p.buildFile(localBlock("1.0.0+build.3"));
		// play() is private in the APK, so this compiles only against the publicized named jar.
		p.javaSource("Uses", "public class Uses {\n\tvoid run() {\n\t\tandroid.util.Log.i(\"a\", \"b\");\n\t\tnew com.example.Player().play();\n\t}\n}\n");

		BuildResult result = p.runner("compileJava").build();
		assertEquals(TaskOutcome.SUCCESS, result.task(":compileJava").getOutcome());
	}

	@Test
	void secondRunHitsCache() {
		FunctionalProject p = FunctionalProject.create("cache");
		// A mapping unique to this run gives a cache entry no earlier run has built.
		String unique = "u" + System.nanoTime();
		p.writeRelease("1.0.0+build.3", "c\t" + unique + "\tClass_9\tcom/example/" + unique + "\n");
		p.buildFile(localBlock("1.0.0+build.3"));

		BuildResult first = p.runner("compileJava", "--info").build();
		assertTrue(first.getOutput().contains("Building named jar"), "first run did not build");
		BuildResult second = p.runner("compileJava", "--info").build();
		assertFalse(second.getOutput().contains("Building named jar"), second.getOutput());
	}

	@Test
	void lockWrittenFromLatest() throws Exception {
		FunctionalProject p = FunctionalProject.create("lock");
		p.publishRelease("1.0.0+build.2");
		p.publishRelease("1.0.0+build.3");
		p.publishRelease("0.9.0+build.7");
		p.buildFile(remoteBlock(p));

		p.runner("compileJava").build();
		assertTrue(Files.readString(p.dir.resolve("yt-loom.lock")).contains("mappings=1.0.0+build.3"));
	}

	@Test
	void versionsAloneFindApksInProjectDirectoryAndCompileAgainstNewest() throws Exception {
		FunctionalProject p = FunctionalProject.create("defaults");
		p.publishRelease("1.0.0+build.3");
		for (String version : new String[] {"0.9.0", "1.0.0"}) {
			String apk = "youtube-" + version + ".apk";
			Files.move(p.apkDir.resolve(apk), p.dir.resolve(apk));
		}
		p.buildFile("\tversions = ['0.9.0', '1.0.0']\n\tmappingsRepository = '" + p.maven.toUri() + "'");

		BuildResult result = p.runner("compileJava").build();
		assertEquals(TaskOutcome.SUCCESS, result.task(":compileJava").getOutcome());
		assertTrue(Files.readString(p.dir.resolve("yt-loom.lock")).contains("mappings=1.0.0+build.3"));
	}

	@Test
	void compilesForJava17ByDefault() throws Exception {
		FunctionalProject p = FunctionalProject.create("release");
		p.writeRelease("1.0.0+build.3", "");
		p.buildFile(localBlock("1.0.0+build.3"));

		p.runner("compileJava").build();
		byte[] uses = Files.readAllBytes(p.dir.resolve("build/classes/java/main/Uses.class"));
		assertEquals(61, uses[7], "class file major version");
	}

	@Test
	void offlineWithLock() throws Exception {
		FunctionalProject p = FunctionalProject.create("offline");
		p.publishRelease("1.0.0+build.3");
		// Without the version listing a lookup of the latest build fails, so this proves the lock spares it.
		Files.delete(p.maven.resolve("com/github/Crafter-Y/yt-re/yt-mappings/maven-metadata.xml"));
		Files.writeString(p.dir.resolve("yt-loom.lock"), "mappings=1.0.0+build.3\n");
		p.buildFile(remoteBlock(p));

		p.runner("compileJava").build();
		BuildResult offline = p.runner("compileJava", "--offline", "--rerun-tasks").build();
		assertEquals(TaskOutcome.SUCCESS, offline.task(":compileJava").getOutcome());
	}

	@Test
	void missingApkFailsConfiguration() throws Exception {
		FunctionalProject p = FunctionalProject.create("missing-apk");
		p.writeRelease("1.0.0+build.3", "");
		Files.delete(p.apkDir.resolve("youtube-0.9.0.apk"));
		p.buildFile(localBlock("1.0.0+build.3"));

		BuildResult result = p.runner("compileJava").buildAndFail();
		assertTrue(result.getOutput().contains("Missing youtube-0.9.0.apk"), result.getOutput());
	}

	@Test
	void refreshMappingsUpdatesLockEvenWhenItsBuildIsGone() throws Exception {
		FunctionalProject p = FunctionalProject.create("refresh");
		p.publishRelease("1.0.0+build.3");
		// The locked build was deleted from the repository; setup must not fetch it when refreshMappings is asked for.
		Files.writeString(p.dir.resolve("yt-loom.lock"), "mappings=1.0.0+build.2\n");
		p.buildFile(remoteBlock(p));

		p.runner("refreshMappings").build();
		assertTrue(Files.readString(p.dir.resolve("yt-loom.lock")).contains("mappings=1.0.0+build.3"));
	}

	@Test
	void lockOfAnotherVersionIsReResolved() throws Exception {
		FunctionalProject p = FunctionalProject.create("stale-lock");
		p.publishRelease("1.0.0+build.3");
		p.publishRelease("0.9.0+build.7");
		// Left over from when the project compiled against 0.9.0.
		Files.writeString(p.dir.resolve("yt-loom.lock"), "mappings=0.9.0+build.7\n");
		p.buildFile(remoteBlock(p));

		BuildResult result = p.runner("compileJava").build();
		assertEquals(TaskOutcome.SUCCESS, result.task(":compileJava").getOutcome());
		assertTrue(Files.readString(p.dir.resolve("yt-loom.lock")).contains("mappings=1.0.0+build.3"));
	}

	@Test
	void androidSdkWithoutPlatformFails() throws Exception {
		FunctionalProject p = FunctionalProject.create("no-sdk");
		p.writeRelease("1.0.0+build.3", "");
		Path empty = Files.createDirectories(p.dir.resolve("empty-sdk"));
		p.gradleProperties("ytLoom.androidSdk=" + FunctionalProject.slashes(empty));
		p.buildFile(localBlock("1.0.0+build.3"));
		Map<String, String> env = new HashMap<>(System.getenv());
		env.remove("ANDROID_HOME");
		env.remove("ANDROID_SDK_ROOT");

		BuildResult result = p.runner("compileJava").withEnvironment(env).buildAndFail();
		assertTrue(result.getOutput().contains("platforms;android-35"), result.getOutput());
	}
}
