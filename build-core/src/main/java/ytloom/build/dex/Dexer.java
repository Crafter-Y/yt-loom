package ytloom.build.dex;

import com.android.tools.r8.BaseCompilerCommand;
import com.android.tools.r8.CompilationFailedException;
import com.android.tools.r8.CompilationMode;
import com.android.tools.r8.D8;
import com.android.tools.r8.D8Command;
import com.android.tools.r8.Diagnostic;
import com.android.tools.r8.DiagnosticsHandler;
import com.android.tools.r8.JdkClassFileProvider;
import com.android.tools.r8.OutputMode;
import com.android.tools.r8.R8;
import com.android.tools.r8.R8Command;
import com.android.tools.r8.origin.Origin;
import ytloom.build.Dirs;
import ytloom.build.LoomBuildException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** D8 and R8 for yt-loom: release mode, min API 26, Android platform classes as library. */
public final class Dexer {
	public static final int MIN_API = 26;

	/** Names must stay (patch data and reflection) and YouTube's classes are missing, so R8 only removes. */
	private static final List<String> SHRINK_ONLY = List.of(
			"-dontobfuscate",
			"-dontoptimize",
			"-keepattributes *",
			"-dontwarn **");

	/** Drops infos such as library rules that match nothing. */
	private static final DiagnosticsHandler QUIET = new DiagnosticsHandler() {
		@Override
		public void info(Diagnostic info) {
		}
	};

	private interface Compiler<B extends BaseCompilerCommand.Builder<?, B>> {
		void run(B builder) throws CompilationFailedException;
	}

	private Dexer() {
	}

	/** @param androidJar null uses the running JDK (tests without an Android SDK) */
	public static byte[] dex(Map<String, byte[]> classes, Path androidJar) {
		return compile(D8Command.builder(QUIET), classes, androidJar, builder -> D8.run(builder.build()));
	}

	/** Like {@link #dex}, but removes unused code from the classes below {@code shrinkable}. */
	public static byte[] shrink(Map<String, byte[]> classes, Path androidJar, String shrinkable, List<String> rules) {
		List<String> config = new ArrayList<>(SHRINK_ONLY);
		for (String name : classes.keySet()) {
			if (!name.startsWith(shrinkable)) config.add("-keep class " + name.replace('/', '.') + " { *; <init>(...); }");
		}
		config.addAll(rules);
		R8Command.Builder r8 = R8Command.builder(QUIET).addProguardConfiguration(config, Origin.unknown());
		return compile(r8, classes, androidJar, builder -> R8.run(builder.build()));
	}

	private static <B extends BaseCompilerCommand.Builder<?, B>> byte[] compile(B builder, Map<String, byte[]> classes,
			Path androidJar, Compiler<B> compiler) {
		Path out = null;
		try {
			out = Files.createTempDirectory("yt-loom-dex");
			builder.setMinApiLevel(MIN_API).setMode(CompilationMode.RELEASE).setOutput(out, OutputMode.DexIndexed);
			classes.values().forEach(bytes -> builder.addClassProgramData(bytes, Origin.unknown()));
			if (androidJar != null) {
				builder.addLibraryFiles(androidJar);
				compiler.run(builder);
			} else {
				try (JdkClassFileProvider jdk = (JdkClassFileProvider) JdkClassFileProvider.fromSystemJdk()) {
					builder.addLibraryResourceProvider(jdk);
					compiler.run(builder);
				}
			}
			List<Path> dexes;
			try (Stream<Path> files = Files.list(out)) {
				dexes = files.filter(p -> p.getFileName().toString().endsWith(".dex")).sorted().toList();
			}
			if (dexes.size() != 1) {
				throw new LoomBuildException(List.of("the extension produced " + dexes.size() + " dex files; it must fit in one"));
			}
			return Files.readAllBytes(dexes.getFirst());
		} catch (CompilationFailedException e) {
			throw new LoomBuildException(List.of("D8/R8 failed: " + e.getMessage()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} finally {
			if (out != null) delete(out);
		}
	}

	private static void delete(Path dir) {
		try {
			Dirs.deleteRecursively(dir);
		} catch (IOException ignored) {
			// temp folder
		}
	}
}
