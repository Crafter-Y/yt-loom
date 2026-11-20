package ytloom.gradle;

import org.gradle.testkit.runner.GradleRunner;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import ytloom.gradle.apk.Md5Cache;
import ytloom.gradle.mappings.MavenLayout;
import ytloom.testing.FixtureApk;
import ytloom.gradle.testing.TestClasses;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A throwaway consumer project for TestKit: fixture APKs for 1.0.0 (class {@code a} with private {@code a()V}, named
 * {@code com.example.Player.play}) and 0.9.0, a release layout {@code releases/<build>/<assets>}, and a fake SDK.
 *
 * <p>Projects live under the build directory, not a JUnit temp dir: Gradle daemons keep files open on Windows.
 */
final class FunctionalProject {
	final Path dir;
	final Path apkDir;
	final Path releases;
	final Path maven;
	final Path sdk;

	private FunctionalProject(Path dir) {
		this.dir = dir;
		this.apkDir = dir.resolve("apks");
		this.releases = dir.resolve("releases");
		this.maven = dir.resolve("maven");
		this.sdk = dir.resolve("sdk");
	}

	static FunctionalProject create(String name) {
		try {
			Path base = Path.of(System.getProperty("functionalTest.dir", "build/functional"));
			Files.createDirectories(base);
			FunctionalProject project = new FunctionalProject(Files.createTempDirectory(base, name + "-"));
			Files.writeString(project.dir.resolve("settings.gradle"), "rootProject.name = 'consumer'\n");
			project.writeApks();
			project.writeFakeSdk();
			project.gradleProperties("ytLoom.androidSdk=" + slashes(project.sdk));
			project.javaSource("Uses", "public class Uses {\n\tvoid run() {\n\t\tnew com.example.Player().play();\n\t}\n}\n");
			return project;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	static String slashes(Path path) {
		return path.toAbsolutePath().toString().replace('\\', '/');
	}

	private void writeApks() {
		FixtureApk.create(apkDir.resolve("youtube-1.0.0.apk"), Map.of("a", TestClasses.simpleClass("a", "a", Opcodes.ACC_PRIVATE)));
		FixtureApk.create(apkDir.resolve("youtube-0.9.0.apk"), Map.of("b", TestClasses.simpleClass("b", "c", Opcodes.ACC_PRIVATE)));
	}

	String md5(String version) {
		try {
			return Md5Cache.compute(apkDir.resolve("youtube-" + version + ".apk"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Writes {@code releases/<build>/} with the assets of a release for 1.0.0 and 0.9.0; returns that folder. */
	Path writeRelease(String build, String extraMergedLines) {
		try {
			Path out = releases.resolve(build);
			Files.createDirectories(out);
			Files.writeString(out.resolve("yt-mappings-" + build + "-mergedv2.tiny"),
					"tiny\t2\t0\tofficial\tintermediary\tnamed\n"
							+ "c\ta\tClass_1\tcom/example/Player\n"
							+ "\tm\t()V\ta\tmethod_1\tplay\n"
							+ extraMergedLines);
			Files.writeString(out.resolve("yt-mappings-" + build + "-v2.tiny"),
					"tiny\t2\t0\tintermediary\tnamed\nc\tClass_1\tcom/example/Player\n\tm\t()V\tmethod_1\tplay\n");
			Files.writeString(out.resolve("intermediary-1.0.0.tiny"), "v1\tofficial\tintermediary\nCLASS\ta\tClass_1\nMETHOD\ta\t()V\ta\tmethod_1\n");
			Files.writeString(out.resolve("intermediary-0.9.0.tiny"), "v1\tofficial\tintermediary\nCLASS\tb\tClass_1\nMETHOD\tb\t()V\tc\tmethod_1\n");
			Files.writeString(out.resolve("yt-mappings-" + build + ".json"), "{\n"
					+ "  \"schemaVersion\": 1,\n"
					+ "  \"mappings\": \"" + build + "\",\n"
					+ "  \"compileVersion\": \"1.0.0\",\n"
					+ "  \"package\": \"com.google.android.youtube\",\n"
					+ "  \"versions\": {\n"
					+ "    \"0.9.0\": { \"apkMd5\": \"" + md5("0.9.0") + "\" },\n"
					+ "    \"1.0.0\": { \"apkMd5\": \"" + md5("1.0.0") + "\" }\n"
					+ "  }\n"
					+ "}\n");
			return out;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Writes the release like {@link #writeRelease} and publishes it to the Maven repository {@code maven/}. */
	void publishRelease(String build) {
		MavenLayout.publish(writeRelease(build, ""), maven, build);
	}

	private void writeFakeSdk() throws IOException {
		Path jar = sdk.resolve("platforms/android-35/android.jar");
		Files.createDirectories(jar.getParent());
		ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "android/util/Log", null, "java/lang/Object", null);
		MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "i", "(Ljava/lang/String;Ljava/lang/String;)I", null, null);
		mv.visitCode();
		mv.visitInsn(Opcodes.ICONST_0);
		mv.visitInsn(Opcodes.IRETURN);
		mv.visitMaxs(0, 0);
		mv.visitEnd();
		cw.visitEnd();
		try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
			zip.putNextEntry(new ZipEntry("android/util/Log.class"));
			zip.write(cw.toByteArray());
		}
	}

	void buildFile(String ytLoomBlock) {
		write("build.gradle", "plugins {\n\tid 'yt-loom'\n}\n\nytLoom {\n" + ytLoomBlock + "\n}\n");
	}

	void gradleProperties(String... lines) {
		write("gradle.properties", String.join("\n", lines) + "\n");
	}

	void javaSource(String className, String source) {
		write("src/main/java/" + className + ".java", source);
	}

	void write(String relative, String content) {
		try {
			Path file = dir.resolve(relative);
			Files.createDirectories(file.getParent());
			Files.writeString(file, content);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	GradleRunner runner(String... arguments) {
		return GradleRunner.create()
				.withProjectDir(dir.toFile())
				.withPluginClasspath()
				.withArguments(List.of(arguments));
	}
}
