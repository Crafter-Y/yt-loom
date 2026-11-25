package ytloom.gradle;

import org.gradle.testkit.runner.BuildResult;
import org.junit.jupiter.api.Test;
import ytloom.gradle.patch.PatcherCli;
import ytloom.testing.InMemoryCompiler;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.*;

/** patchRevanced and patchMorphe with a fake CLI in place of the downloaded one: it records the arguments it gets. */
class PatchTaskFunctionalTest {
	private static final String FAKE_CLI = "public class FakeCli {\n"
			+ "\tpublic static void main(String[] args) throws Exception {\n"
			+ "\t\tjava.nio.file.Files.write(java.nio.file.Path.of(\"args.txt\"), java.util.List.of(args));\n"
			+ "\t}\n}\n";

	/** The mixin project, with the fake CLI of {@code cli} in its own patchers folder. */
	private static FunctionalProject project(String name, PatcherCli cli, String ytLoomExtra) throws IOException {
		FunctionalProject p = MixinFunctionalTest.project(name, "");
		String build = Files.readString(p.dir.resolve("build.gradle"));
		p.write("build.gradle", build.replace("\tcompileVersion = '1.0.0'\n", "\tcompileVersion = '1.0.0'\n" + ytLoomExtra));
		p.gradleProperties("ytLoom.androidSdk=" + FunctionalProject.slashes(p.sdk), "ytLoom.patchersDir=patchers");
		writeFakeCli(p.dir.resolve("patchers").resolve(cli.id()).resolve(cli.jarName()));
		return p;
	}

	private static void writeFakeCli(Path jar) throws IOException {
		Map<String, byte[]> classes = InMemoryCompiler.compile(Map.of("FakeCli", FAKE_CLI), List.of());
		Files.createDirectories(jar.getParent());
		Manifest manifest = new Manifest();
		manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, "FakeCli");
		try (OutputStream out = Files.newOutputStream(jar); JarOutputStream zip = new JarOutputStream(out, manifest)) {
			zip.putNextEntry(new JarEntry("FakeCli.class"));
			zip.write(classes.get("FakeCli"));
			zip.closeEntry();
		}
	}

	private static List<String> recordedArgs(FunctionalProject p, String task) throws IOException {
		return Files.readAllLines(p.dir.resolve("build/tmp/" + task + "/args.txt"));
	}

	@Test
	void patchRevancedPatchesTheCompileVersionIntoTheApkFolder() throws Exception {
		FunctionalProject p = project("patch-rv", PatcherCli.REVANCED, "");

		p.runner("patchRevanced", "--args=-d 'Some patch' -p other.rvp -b").build();

		List<String> args = recordedArgs(p, "patchRevanced");
		Path apkDir = MixinFunctionalTest.WORLD.apks().get("1.0.0").getParent();
		assertEquals(List.of("patch", "-o", apkDir.resolve("consumer-1.0.0-revanced.apk").toString(),
				"-t", p.dir.resolve("build/tmp/patchRevanced").toString(),
				"-p", p.dir.resolve("build/libs/consumer-1.0.rvp").toString(), "-b",
				"-d", "Some patch", "-p", "other.rvp", "-b",
				MixinFunctionalTest.WORLD.apks().get("1.0.0").toString()), args);
	}

	@Test
	void patchMorpheTakesVersionOutputFolderAndKeystoreFromConfiguration() throws Exception {
		FunctionalProject p = project("patch-mp", PatcherCli.MORPHE,
				"\tpatchOutputDir = file('patched')\n\tmorpheKeystore = file('my.keystore')\n");

		p.runner("patchMorphe", "--youtube-version=1.1.0").build();

		List<String> args = recordedArgs(p, "patchMorphe");
		assertEquals(List.of("patch", "-o", p.dir.resolve("patched/consumer-1.1.0-morphe.apk").toString(),
				"-t", p.dir.resolve("build/tmp/patchMorphe").toString(),
				"--keystore", p.dir.resolve("my.keystore").toString(),
				"-p", p.dir.resolve("build/libs/consumer-1.0.mpp").toString(),
				MixinFunctionalTest.WORLD.apks().get("1.1.0").toString()), args);
	}

	@Test
	void unconfiguredVersionFails() throws Exception {
		FunctionalProject p = project("patch-unknown", PatcherCli.REVANCED, "");

		BuildResult result = p.runner("patchRevanced", "--youtube-version=2.0.0").buildAndFail();

		assertTrue(result.getOutput().contains("YouTube 2.0.0 is not a configured version; configured: 1.0.0, 1.1.0"),
				result.getOutput());
	}
}
