package ytloom.gradle;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Projects with {@code src/main/res} and resource transforms, against the fixture world. */
class ResourceFunctionalTest {
	static final String TRANSFORM = "package com.example.test;\nimport ytloom.api.res.*;\n"
			+ "@ResourceTransform\npublic class Rename implements ResourceTransformer {\n"
			+ "\tpublic void apply(ResourceContext res) { res.strings(\"values\").set(\"app_name\", \"Loom\"); }\n}\n";

	/** A mixin project on the real SDK (aapt2 reads the fixture APKs' resources), plus the given files. */
	static FunctionalProject withSdk(String name, Map<String, String> files) {
		Path androidJar = MixinFunctionalTest.WORLD.androidJar();
		assumeTrue(androidJar != null, "No Android SDK with platform 35 and build-tools found (ANDROID_HOME)");
		FunctionalProject p = MixinFunctionalTest.project(name, "");
		p.gradleProperties("ytLoom.androidSdk=" + FunctionalProject.slashes(androidJar.getParent().getParent().getParent()));
		files.forEach(p::write);
		return p;
	}

	static String strings(String... names) {
		StringBuilder xml = new StringBuilder("<resources>\n");
		for (String name : names) xml.append("\t<string name=\"").append(name).append("\">Hi</string>\n");
		return xml.append("</resources>\n").toString();
	}

	@Test
	void bundleContainsResources() throws Exception {
		FunctionalProject p = withSdk("res", Map.of(
				"src/main/res/drawable/consumer_icon.xml", "<vector/>",
				"src/main/res/values/strings.xml", strings("consumer_hello")));

		p.runner("generateRevancedPatch", "generateMorphePatch").build();

		for (String bundle : List.of("build/libs/consumer-1.0.rvp", "build/libs/consumer-1.0.mpp")) {
			List<String> entries = MixinFunctionalTest.entries(p.dir.resolve(bundle));
			assertTrue(entries.contains("loom/consumer/res.txt"), entries.toString());
			assertTrue(entries.contains("loom/consumer/res/res/drawable/consumer_icon.xml"), entries.toString());
			assertTrue(entries.contains("loom/consumer/res/res/values/strings.xml"), entries.toString());
		}
	}

	@Test
	void clashFailsBuild() {
		FunctionalProject p = withSdk("clash", Map.of("src/main/res/values/strings.xml", strings("app_name")));

		BuildResult result = p.runner("buildLoomData").buildAndFail();

		assertTrue(result.getOutput().contains("resource string/app_name"), result.getOutput());
	}

	@Test
	void prefixWarningShown() {
		FunctionalProject p = withSdk("prefix", Map.of("src/main/res/values/strings.xml", strings("hello")));

		BuildResult result = p.runner("buildLoomData").build();

		assertEquals(TaskOutcome.SUCCESS, result.task(":buildLoomData").getOutcome());
		assertTrue(result.getOutput().contains("string/hello does not start with consumer_"), result.getOutput());
	}

	@Test
	void prefixWarningShownWhenUpToDate() {
		FunctionalProject p = withSdk("prefix-again", Map.of("src/main/res/values/strings.xml", strings("hello")));
		p.runner("buildLoomData").build();

		BuildResult again = p.runner("buildLoomData").build();

		assertEquals(TaskOutcome.UP_TO_DATE, again.task(":buildLoomData").getOutcome());
		assertTrue(again.getOutput().contains("string/hello does not start with consumer_"), again.getOutput());
	}

	@Test
	void transformCompilesAndShips() throws Exception {
		FunctionalProject p = MixinFunctionalTest.project("transform", "");
		p.write("src/main/java/com/example/test/Rename.java", TRANSFORM);

		p.runner("generateRevancedPatch").build();

		Path bundle = p.dir.resolve("build/libs/consumer-1.0.rvp");
		List<String> entries = MixinFunctionalTest.entries(bundle);
		assertTrue(entries.contains("ytloom/p/consumer/t/com/example/test/Rename.class"), entries.toString());
		assertTrue(entries.contains("ytloom/p/consumer/api/res/ResourceContext.class"), entries.toString());
		try (JarFile jar = new JarFile(bundle.toFile())) {
			byte[] dex = jar.getInputStream(jar.getJarEntry("loom/consumer/1.0.0/extension.dex")).readAllBytes();
			Set<String> classes = new DexBackedDexFile(Opcodes.forApi(26), dex).getClasses().stream()
					.map(ClassDef::getType).collect(Collectors.toSet());
			assertTrue(classes.contains("Lcom/example/test/HideAdsMixin;"), classes.toString());
			assertFalse(classes.contains("Lcom/example/test/Rename;"), classes.toString());
		}
	}

	@Test
	void noResNoAapt2Needed() {
		// The default functional project's SDK has android.jar but no build-tools.
		FunctionalProject p = MixinFunctionalTest.project("nores", "");

		BuildResult result = p.runner("generateRevancedPatch").build();

		assertEquals(TaskOutcome.SUCCESS, result.task(":generateRevancedPatch").getOutcome());
	}
}
