package ytloom.build.dex;

import com.android.tools.r8.CompilationFailedException;
import com.android.tools.r8.CompilationMode;
import com.android.tools.r8.D8;
import com.android.tools.r8.D8Command;
import com.android.tools.r8.JdkClassFileProvider;
import com.android.tools.r8.OutputMode;
import com.android.tools.r8.origin.Origin;
import ytloom.build.LoomBuildException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** D8 for yt-loom: release mode, min API 26, Android platform classes as library. */
public final class Dexer {
	public static final int MIN_API = 26;

	private Dexer() {
	}

	/**
	 * @param androidJar the platform library; null uses the running JDK (tests without an Android SDK)
	 * @return the single {@code classes.dex}
	 */
	public static byte[] dex(Map<String, byte[]> classes, Path androidJar) {
		Path out = null;
		try {
			out = Files.createTempDirectory("yt-loom-d8");
			D8Command.Builder builder = D8Command.builder()
					.setMinApiLevel(MIN_API)
					.setMode(CompilationMode.RELEASE)
					.setOutput(out, OutputMode.DexIndexed);
			classes.values().forEach(bytes -> builder.addClassProgramData(bytes, Origin.unknown()));
			if (androidJar != null) {
				builder.addLibraryFiles(androidJar);
				D8.run(builder.build());
			} else {
				try (JdkClassFileProvider jdk = (JdkClassFileProvider) JdkClassFileProvider.fromSystemJdk()) {
					builder.addLibraryResourceProvider(jdk);
					D8.run(builder.build());
				}
			}
			List<Path> dexes;
			try (Stream<Path> files = Files.list(out)) {
				dexes = files.filter(p -> p.getFileName().toString().endsWith(".dex")).sorted().toList();
			}
			if (dexes.size() != 1) {
				throw new LoomBuildException(List.of("the extension produced " + dexes.size() + " dex files; it must fit in one"));
			}
			return Files.readAllBytes(dexes.get(0));
		} catch (CompilationFailedException e) {
			throw new LoomBuildException(List.of("D8 failed: " + e.getMessage()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} finally {
			if (out != null) delete(out);
		}
	}

	private static void delete(Path dir) {
		try (Stream<Path> walk = Files.walk(dir)) {
			walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
		} catch (IOException ignored) {
			// temp folder
		}
	}
}
