package ytloom.gradle;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;
import ytloom.testing.FixtureWorld;

import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** Mixin projects against the two-version fixture world (1.0.0 = compile version, 1.1.0). */
class MixinFunctionalTest {
	static final FixtureWorld WORLD = FixtureWorld.create(
			Path.of(System.getProperty("functionalTest.dir", "build/functional")).resolve("fixture-world"));

	static final String MIXIN = "package com.example.test;\nimport ytloom.api.*;\nimport com.example.*;\n"
			+ "@Mixin(Player.class)\npublic class HideAdsMixin {\n\tpublic HideAdsMixin(Player p) {}\n"
			+ "\t@Inject(method = \"play\", at = @At(\"HEAD\"), cancellable = true)\n"
			+ "\tprivate void onPlay(Video v, CallbackInfo ci) { if (v.isAd()) ci.cancel(); }\n"
			+ "EXTRA}\n";

	static FunctionalProject project(String name, String extra) {
		FunctionalProject p = FunctionalProject.create(name);
		p.javaSource("Uses", "public class Uses {}\n");
		Path release = WORLD.writeRelease(p.dir.resolve("release"), "1.0.0+build.1");
		Path apkDir = WORLD.apks().get("1.0.0").getParent();
		p.write("build.gradle", "plugins {\n\tid 'yt-loom'\n}\n\nversion = '1.0'\ndescription = 'Hides ads'\n\nytLoom {\n"
				+ "\tapkDir = file('" + FunctionalProject.slashes(apkDir) + "')\n"
				+ "\tversions = ['1.0.0', '1.1.0']\n"
				+ "\tcompileVersion = '1.0.0'\n"
				+ "\tmappingsSource = file('" + FunctionalProject.slashes(release) + "')\n}\n");
		p.write("src/main/java/com/example/test/HideAdsMixin.java", MIXIN.replace("EXTRA", extra));
		return p;
	}

	static List<String> entries(Path jar) throws Exception {
		try (JarFile file = new JarFile(jar.toFile())) {
			return file.stream().map(e -> e.getName()).collect(Collectors.toList());
		}
	}

	@Test
	void generatesRevancedBundle() throws Exception {
		// Also shows that a project without src/main/res needs no aapt2: the fake SDK has no build-tools.
		FunctionalProject p = project("rvp", "");
		BuildResult result = p.runner("generateRevancedPatch").build();
		assertEquals(TaskOutcome.SUCCESS, result.task(":generateRevancedPatch").getOutcome());
		Path bundle = p.dir.resolve("build/libs/consumer-1.0.rvp");
		List<String> entries = entries(bundle);
		assertTrue(entries.contains("classes.dex"), entries.toString());
		assertTrue(entries.contains("loom/consumer/1.0.0/extension.dex"), entries.toString());
		assertTrue(entries.contains("loom/consumer/1.1.0/extension.dex"), entries.toString());
		assertTrue(entries.contains("ytloom/p/consumer/pt/revanced/LoomRevanced.class"), entries.toString());
		try (JarFile jar = new JarFile(bundle.toFile())) {
			assertEquals("22.0.1", jar.getManifest().getMainAttributes().getValue("Patcher-Version"));
			assertEquals("GPL-3.0-only", jar.getManifest().getMainAttributes().getValue("License"));
		}
	}

	@Test
	void generatesMorpheBundle() throws Exception {
		FunctionalProject p = project("mpp", "");
		p.runner("generateMorphePatch").build();
		List<String> entries = entries(p.dir.resolve("build/libs/consumer-1.0.mpp"));
		assertTrue(entries.contains("classes.dex"), entries.toString());
		assertTrue(entries.contains("loom/consumer/1.1.0/extension.dex"), entries.toString());
		assertTrue(entries.contains("ytloom/p/consumer/pt/morphe/LoomMorphe.class"), entries.toString());
	}

	@Test
	void injectIntoMethodMissingInAVersionFailsBuild() {
		FunctionalProject p = project("missing", "\t@Inject(method = \"legacy\", at = @At(\"HEAD\")) void onLegacy(CallbackInfo ci) {}\n");
		BuildResult result = p.runner("buildLoomData").buildAndFail();
		String output = result.getOutput();
		assertTrue(output.contains("HideAdsMixin") && output.contains("legacy"), output);
		assertTrue(output.contains("In 1.1.0:"), output);
	}

	@Test
	void injectAtInvokeBuildsBundle() throws Exception {
		FunctionalProject p = project("invoke", "\t@Inject(method = \"render\", at = @At(value = \"INVOKE\","
				+ " target = \"Lcom/example/Video;isAd()Z\", ordinal = 1)) void onRender(Video v, CallbackInfo ci) {}\n");
		p.runner("generateRevancedPatch").build();
		assertTrue(entries(p.dir.resolve("build/libs/consumer-1.0.rvp")).contains("loom/consumer/1.1.0/extension.dex"));
	}

	@Test
	void secondRunIsUpToDate() {
		FunctionalProject p = project("uptodate", "");
		p.runner("buildLoomData").build();
		BuildResult second = p.runner("buildLoomData").build();
		assertEquals(TaskOutcome.UP_TO_DATE, second.task(":buildLoomData").getOutcome());
	}
}
