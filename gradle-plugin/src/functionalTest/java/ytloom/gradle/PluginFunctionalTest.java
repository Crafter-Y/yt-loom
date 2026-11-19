package ytloom.gradle;

import com.sun.net.httpserver.HttpServer;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class PluginFunctionalTest {
	private HttpServer server;

	@AfterEach
	void stopServer() {
		if (server != null) server.stop(0);
	}

	/** Serves the GitHub releases API for Crafter-Y/yt-re with the given tags; returns its base URL. */
	private String githubApi(List<String> tags) throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/repos/Crafter-Y/yt-re/releases", exchange -> {
			String body = exchange.getRequestURI().getQuery().endsWith("&page=1")
					? tags.stream().map(t -> "{\"tag_name\":\"" + t + "\"}").collect(Collectors.joining(",", "[", "]"))
					: "[]";
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, bytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(bytes);
			}
		});
		server.start();
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	private static String localBlock(FunctionalProject p, String build) {
		return "\tapkDir = file('apks')\n"
				+ "\tversions = ['0.9.0', '1.0.0']\n"
				+ "\tmappings = '" + build + "'\n"
				+ "\tmappingsSource = file('releases/" + build + "')";
	}

	private static String remoteBlock() {
		return "\tapkDir = file('apks')\n\tversions = ['0.9.0', '1.0.0']";
	}

	@Test
	void compilesAgainstNamedJar() {
		FunctionalProject p = FunctionalProject.create("compiles");
		p.writeRelease("1.0.0+build.3", "");
		p.buildFile(localBlock(p, "1.0.0+build.3"));

		BuildResult result = p.runner("compileJava").build();
		assertEquals(TaskOutcome.SUCCESS, result.task(":compileJava").getOutcome());
	}

	@Test
	void secondRunHitsCache() {
		FunctionalProject p = FunctionalProject.create("cache");
		// A mapping unique to this run gives a cache entry no earlier run has built.
		String unique = "u" + System.nanoTime();
		p.writeRelease("1.0.0+build.3", "c\t" + unique + "\tClass_9\tcom/example/" + unique + "\n");
		p.buildFile(localBlock(p, "1.0.0+build.3"));

		BuildResult first = p.runner("compileJava", "--info").build();
		assertTrue(first.getOutput().contains("Building named jar"), "first run did not build");
		BuildResult second = p.runner("compileJava", "--info").build();
		assertFalse(second.getOutput().contains("Building named jar"), second.getOutput());
	}

	@Test
	void unpinnedLocalSourceUsesItsBuild() {
		FunctionalProject p = FunctionalProject.create("local-unpinned");
		p.writeRelease("1.0.0+build.local", "");
		p.buildFile("\tapkDir = file('apks')\n\tversions = ['0.9.0', '1.0.0']\n\tmappingsSource = file('releases/1.0.0+build.local')");

		p.runner("compileJava").build();
		assertFalse(Files.exists(p.dir.resolve("yt-loom.lock")), "a local source needs no lock");
	}

	@Test
	void lockWrittenFromLatest() throws Exception {
		FunctionalProject p = FunctionalProject.create("lock");
		p.writeRelease("1.0.0+build.3", "");
		String api = githubApi(List.of("1.0.0+build.2", "1.0.0+build.3", "0.9.0+build.7"));
		p.gradleProperties("ytLoom.androidSdk=" + FunctionalProject.slashes(p.sdk),
				"ytLoom.mappingsBaseUrl=" + p.releases.toUri(),
				"ytLoom.githubApi=" + api);
		p.buildFile(remoteBlock());

		p.runner("compileJava").build();
		assertTrue(Files.readString(p.dir.resolve("yt-loom.lock")).contains("mappings=1.0.0+build.3"));
	}

	@Test
	void offlineWithLock() throws Exception {
		FunctionalProject p = FunctionalProject.create("offline");
		p.writeRelease("1.0.0+build.3", "");
		Files.writeString(p.dir.resolve("yt-loom.lock"), "mappings=1.0.0+build.3\n");
		p.gradleProperties("ytLoom.androidSdk=" + FunctionalProject.slashes(p.sdk),
				"ytLoom.mappingsBaseUrl=" + p.releases.toUri(),
				"ytLoom.githubApi=http://127.0.0.1:1");
		p.buildFile(remoteBlock());

		p.runner("compileJava").build();
		BuildResult offline = p.runner("compileJava", "--offline", "--rerun-tasks").build();
		assertEquals(TaskOutcome.SUCCESS, offline.task(":compileJava").getOutcome());
	}

	@Test
	void missingApkFailsConfiguration() throws Exception {
		FunctionalProject p = FunctionalProject.create("missing-apk");
		p.writeRelease("1.0.0+build.3", "");
		Files.delete(p.apkDir.resolve("youtube-0.9.0.apk"));
		p.buildFile(localBlock(p, "1.0.0+build.3"));

		BuildResult result = p.runner("compileJava").buildAndFail();
		assertTrue(result.getOutput().contains("Missing youtube-0.9.0.apk"), result.getOutput());
	}

	@Test
	void refreshMappingsUpdatesLock() throws Exception {
		FunctionalProject p = FunctionalProject.create("refresh");
		p.writeRelease("1.0.0+build.2", "");
		p.writeRelease("1.0.0+build.3", "");
		Files.writeString(p.dir.resolve("yt-loom.lock"), "mappings=1.0.0+build.2\n");
		String api = githubApi(List.of("1.0.0+build.2", "1.0.0+build.3"));
		p.gradleProperties("ytLoom.androidSdk=" + FunctionalProject.slashes(p.sdk),
				"ytLoom.mappingsBaseUrl=" + p.releases.toUri(),
				"ytLoom.githubApi=" + api);
		p.buildFile(remoteBlock());

		p.runner("refreshMappings").build();
		assertTrue(Files.readString(p.dir.resolve("yt-loom.lock")).contains("mappings=1.0.0+build.3"));
	}

	@Test
	void lockOfAnotherVersionIsReResolved() throws Exception {
		FunctionalProject p = FunctionalProject.create("stale-lock");
		p.writeRelease("1.0.0+build.3", "");
		// Left over from when the project compiled against 0.9.0.
		Files.writeString(p.dir.resolve("yt-loom.lock"), "mappings=0.9.0+build.7\n");
		String api = githubApi(List.of("1.0.0+build.3", "0.9.0+build.7"));
		p.gradleProperties("ytLoom.androidSdk=" + FunctionalProject.slashes(p.sdk),
				"ytLoom.mappingsBaseUrl=" + p.releases.toUri(),
				"ytLoom.githubApi=" + api);
		p.buildFile(remoteBlock());

		BuildResult result = p.runner("compileJava").build();
		assertEquals(TaskOutcome.SUCCESS, result.task(":compileJava").getOutcome());
		assertTrue(Files.readString(p.dir.resolve("yt-loom.lock")).contains("mappings=1.0.0+build.3"));
	}

	@Test
	void refreshMappingsRepairsLockOfMissingRelease() throws Exception {
		FunctionalProject p = FunctionalProject.create("dead-lock");
		p.writeRelease("1.0.0+build.3", "");
		// The locked release was deleted; setup must not fetch it when refreshMappings is what was asked for.
		Files.writeString(p.dir.resolve("yt-loom.lock"), "mappings=1.0.0+build.9\n");
		String api = githubApi(List.of("1.0.0+build.3"));
		p.gradleProperties("ytLoom.androidSdk=" + FunctionalProject.slashes(p.sdk),
				"ytLoom.mappingsBaseUrl=" + p.releases.toUri(),
				"ytLoom.githubApi=" + api);
		p.buildFile(remoteBlock());

		p.runner("refreshMappings").build();
		assertTrue(Files.readString(p.dir.resolve("yt-loom.lock")).contains("mappings=1.0.0+build.3"));
	}

	@Test
	void compilesAgainstAndroid() {
		FunctionalProject p = FunctionalProject.create("android");
		p.writeRelease("1.0.0+build.3", "");
		p.buildFile(localBlock(p, "1.0.0+build.3"));
		p.javaSource("Uses", "public class Uses {\n\tvoid run() {\n\t\tandroid.util.Log.i(\"a\", \"b\");\n\t\tnew com.example.Player().play();\n\t}\n}\n");

		BuildResult result = p.runner("compileJava").build();
		assertEquals(TaskOutcome.SUCCESS, result.task(":compileJava").getOutcome());
	}

	@Test
	void missingAndroidSdkFails() throws Exception {
		FunctionalProject p = FunctionalProject.create("no-sdk");
		p.writeRelease("1.0.0+build.3", "");
		Path empty = Files.createDirectories(p.dir.resolve("empty-sdk"));
		p.gradleProperties("ytLoom.androidSdk=" + FunctionalProject.slashes(empty));
		p.buildFile(localBlock(p, "1.0.0+build.3"));
		Map<String, String> env = new HashMap<>(System.getenv());
		env.remove("ANDROID_HOME");
		env.remove("ANDROID_SDK_ROOT");

		BuildResult result = p.runner("compileJava").withEnvironment(env).buildAndFail();
		assertTrue(result.getOutput().contains("platforms;android-35"), result.getOutput());
	}
}
