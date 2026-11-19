package ytloom.gradle.testing;

import com.android.tools.r8.CompilationFailedException;
import com.android.tools.r8.CompilationMode;
import com.android.tools.r8.D8;
import com.android.tools.r8.D8Command;
import com.android.tools.r8.OutputMode;
import com.android.tools.r8.origin.Origin;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Copy of yt-re named-jar's test helper. Builds a minimal APK (only {@code classes.dex}) from JVM class files, for tests. */
public final class FixtureApk {
	private FixtureApk() {
	}

	public static Path create(Path outputApk, Map<String, byte[]> classesByInternalName) {
		try {
			Path dexDir = Files.createTempDirectory("fixture-dex");
			D8Command.Builder builder = D8Command.builder()
					.setMinApiLevel(26)
					.setMode(CompilationMode.RELEASE)
					.setDisableDesugaring(true)
					.setOutput(dexDir, OutputMode.DexIndexed);
			classesByInternalName.values().forEach(bytes -> builder.addClassProgramData(bytes, Origin.unknown()));
			D8.run(builder.build());

			Path parent = outputApk.toAbsolutePath().getParent();
			if (parent != null) Files.createDirectories(parent);
			try (OutputStream out = Files.newOutputStream(outputApk); ZipOutputStream zip = new ZipOutputStream(out)) {
				zip.putNextEntry(new ZipEntry("classes.dex"));
				zip.write(Files.readAllBytes(dexDir.resolve("classes.dex")));
				zip.closeEntry();
			}
			return outputApk;
		} catch (IOException | CompilationFailedException e) {
			throw new RuntimeException("Could not build fixture APK " + outputApk, e);
		}
	}
}
