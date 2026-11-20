package ytloom.testing;

import com.android.tools.r8.CompilationFailedException;
import com.android.tools.r8.CompilationMode;
import com.android.tools.r8.D8;
import com.android.tools.r8.D8Command;
import com.android.tools.r8.OutputMode;
import com.android.tools.r8.origin.Origin;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Based on yt-re named-jar's test helper. Builds minimal APKs from JVM class files, for tests. */
public final class FixtureApk {
	private FixtureApk() {
	}

	public static Path create(Path outputApk, Map<String, byte[]> classesByInternalName) {
		try {
			Path parent = outputApk.toAbsolutePath().getParent();
			if (parent != null) Files.createDirectories(parent);
			try (OutputStream out = Files.newOutputStream(outputApk); ZipOutputStream zip = new ZipOutputStream(out)) {
				writeDex(zip, classesByInternalName);
			}
			return outputApk;
		} catch (IOException | CompilationFailedException e) {
			throw new RuntimeException("Could not build fixture APK " + outputApk, e);
		}
	}

	/**
	 * Builds an APK of package {@code com.google.android.youtube} with a resource table, linked by {@code aapt2}.
	 *
	 * @param resFiles path ({@code res/values/strings.xml}) → file text
	 */
	public static Path createWithResources(Path outputApk, Map<String, byte[]> classesByInternalName,
			Map<String, String> resFiles, Path androidJar, Path aapt2) {
		try {
			Path work = Files.createTempDirectory("fixture-res");
			for (Map.Entry<String, String> e : resFiles.entrySet()) {
				Path file = work.resolve(e.getKey());
				Files.createDirectories(file.getParent());
				Files.writeString(file, e.getValue());
			}
			Path manifest = work.resolve("AndroidManifest.xml");
			Files.writeString(manifest, "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\""
					+ " package=\"com.google.android.youtube\"><application/></manifest>\n");
			Path compiled = work.resolve("compiled.zip");
			Path linked = work.resolve("linked.apk");
			run(aapt2.toString(), "compile", "--dir", work.resolve("res").toString(), "-o", compiled.toString());
			run(aapt2.toString(), "link", "-I", androidJar.toString(), "--manifest", manifest.toString(),
					"-o", linked.toString(), compiled.toString());

			Path parent = outputApk.toAbsolutePath().getParent();
			if (parent != null) Files.createDirectories(parent);
			try (OutputStream out = Files.newOutputStream(outputApk); ZipOutputStream zip = new ZipOutputStream(out);
					ZipFile in = new ZipFile(linked.toFile())) {
				for (ZipEntry entry : Collections.list(in.entries())) {
					zip.putNextEntry(new ZipEntry(entry.getName()));
					try (InputStream data = in.getInputStream(entry)) {
						data.transferTo(zip);
					}
					zip.closeEntry();
				}
				writeDex(zip, classesByInternalName);
			}
			return outputApk;
		} catch (IOException | CompilationFailedException e) {
			throw new RuntimeException("Could not build fixture APK " + outputApk, e);
		}
	}

	private static void writeDex(ZipOutputStream zip, Map<String, byte[]> classes) throws IOException, CompilationFailedException {
		Path dexDir = Files.createTempDirectory("fixture-dex");
		D8Command.Builder builder = D8Command.builder()
				.setMinApiLevel(26)
				.setMode(CompilationMode.RELEASE)
				.setDisableDesugaring(true)
				.setOutput(dexDir, OutputMode.DexIndexed);
		classes.values().forEach(bytes -> builder.addClassProgramData(bytes, Origin.unknown()));
		D8.run(builder.build());
		zip.putNextEntry(new ZipEntry("classes.dex"));
		zip.write(Files.readAllBytes(dexDir.resolve("classes.dex")));
		zip.closeEntry();
	}

	private static void run(String... command) throws IOException {
		Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
		String output = new String(process.getInputStream().readAllBytes());
		try {
			if (process.waitFor() != 0) throw new IOException(String.join(" ", command) + " failed:\n" + output);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException(e);
		}
	}
}
