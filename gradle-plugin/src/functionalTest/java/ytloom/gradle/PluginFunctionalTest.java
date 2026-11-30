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
		p.writeRelease("1.0.0+build.3", "c\t" + unique + "\tcom/example/" + unique + "\n");
		p.buildFile(localBlock("1.0.0+build.3"));

		BuildResult first = p.runner("compileJava", "--info").build();
		assertTrue(first.getOutput().contains("Building named jar"), "first run did not build");
		BuildResult second = p.runner("compileJava", "--info").build();
		assertFalse(second.getOutput().contains("Building named jar"), second.getOutput());
	}

	@Test
	void unpinnedUsesTheNewestRelease() {
		FunctionalProject p = FunctionalProject.create("newest");
		p.publishRelease("0.9.0+build.1");
		p.publishRelease("1.0.0+build.2");
		p.publishRelease("1.0.0+build.3");
		p.buildFile(remoteBlock(p));

		BuildResult result = p.runner("compileJava", "--info").build();
		assertTrue(result.getOutput().contains("newest mappings release is 1.0.0+build.3"), result.getOutput());
		assertFalse(Files.exists(p.dir.resolve("yt-loom.lock")));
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
	void missingApkFailsConfiguration() throws Exception {
		FunctionalProject p = FunctionalProject.create("missing-apk");
		p.writeRelease("1.0.0+build.3", "");
		Files.delete(p.apkDir.resolve("youtube-0.9.0.apk"));
		p.buildFile(localBlock("1.0.0+build.3"));

		BuildResult result = p.runner("compileJava").buildAndFail();
		assertTrue(result.getOutput().contains("Missing youtube-0.9.0.apk"), result.getOutput());
	}

	@Test
	void refreshMappingsReportsTheNewestRelease() {
		FunctionalProject p = FunctionalProject.create("refresh");
		p.publishRelease("1.0.0+build.2");
		p.buildFile(remoteBlock(p));
		p.runner("compileJava").build();

		p.publishRelease("1.0.0+build.3");
		BuildResult result = p.runner("refreshMappings").build();
		assertTrue(result.getOutput().contains("Newest mappings release: 1.0.0+build.3"), result.getOutput());
	}

	@Test
	void refreshMappingsOfAPinnedBuildDoesNothing() {
		FunctionalProject p = FunctionalProject.create("refresh-pinned");
		p.publishRelease("1.0.0+build.2");
		p.publishRelease("1.0.0+build.3");
		p.buildFile(remoteBlock(p) + "\n\tmappings = '1.0.0+build.2'");

		BuildResult result = p.runner("refreshMappings").build();
		assertTrue(result.getOutput().contains("pinned to 1.0.0+build.2; nothing to refresh"), result.getOutput());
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
