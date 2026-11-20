package ytloom.build.res;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ytloom.build.res.ProjectResources.FileRes;
import ytloom.build.res.ProjectResources.ValueRes;
import ytloom.build.resolve.Problems;
import ytloom.testing.FixtureWorld;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ResourceCheckTest {
	private static final FixtureWorld WORLD = FixtureWorld.create(Path.of("build/fixture-world"));

	@Test
	void clashPerVersion(@TempDir Path tmp) {
		assumeTrue(WORLD.androidJar() != null, "No Android SDK with platform 35 and build-tools found (ANDROID_HOME)");
		Path aapt2 = Aapt2.locate(WORLD.androidJar());
		Map<String, ApkResources> byVersion = Map.of(
				"1.0.0", ApkResources.read(aapt2, WORLD.apks().get("1.0.0"), tmp.resolve("1.0.0.txt")),
				"1.1.0", ApkResources.read(aapt2, WORLD.apks().get("1.1.0"), tmp.resolve("1.1.0.txt")));
		ProjectResources res = new ProjectResources(List.of(),
				List.of(new ValueRes("string", "only_new", "res/values/strings.xml")));
		Problems problems = new Problems();

		ResourceCheck.check(res, byVersion, "only_", problems, new ArrayList<>());

		assertEquals(List.of("In 1.1.0: resource string/only_new (res/values/strings.xml) already exists in YouTube"),
				problems.list());
	}

	@Test
	void duplicateFails() {
		ProjectResources res = new ProjectResources(
				List.of(new FileRes("drawable", "loom_icon", "res/drawable/loom_icon.png"),
						new FileRes("drawable", "loom_icon", "res/drawable/loom_icon.xml")),
				List.of(new ValueRes("string", "loom_a", "res/values/a.xml"),
						new ValueRes("string", "loom_a", "res/values/b.xml")));
		Problems problems = new Problems();

		ResourceCheck.check(res, Map.of(), "loom_", problems, new ArrayList<>());

		assertEquals(2, problems.list().size(), problems.list().toString());
		assertTrue(problems.list().get(0).contains("drawable/loom_icon"), problems.list().toString());
		assertTrue(problems.list().get(1).contains("string/loom_a"), problems.list().toString());
	}

	@Test
	void sameNameInOtherQualifierIsFine() {
		ProjectResources res = new ProjectResources(
				List.of(new FileRes("drawable", "loom_icon", "res/drawable/loom_icon.png"),
						new FileRes("drawable", "loom_icon", "res/drawable-hdpi/loom_icon.png")),
				List.of(new ValueRes("string", "loom_a", "res/values/strings.xml"),
						new ValueRes("string", "loom_a", "res/values-de/strings.xml")));
		Problems problems = new Problems();

		ResourceCheck.check(res, Map.of(), "loom_", problems, new ArrayList<>());

		assertTrue(problems.isEmpty(), problems.list().toString());
	}

	@Test
	void prefixWarning() {
		ProjectResources res = new ProjectResources(List.of(), List.of(
				new ValueRes("string", "hello", "res/values/strings.xml"),
				new ValueRes("string", "hello", "res/values-de/strings.xml"),
				new ValueRes("string", "loom_ok", "res/values/strings.xml")));
		List<String> warnings = new ArrayList<>();

		ResourceCheck.check(res, Map.of(), "loom_", new Problems(), warnings);

		assertEquals(List.of("string/hello does not start with loom_"), warnings);
	}
}
