package ytloom.gradle.apk;

import org.gradle.api.GradleException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;

/** Checks that {@code youtube-<version>.apk} exists in the APK folder and has the release's MD5. */
public final class ApkVerifier {
	private ApkVerifier() {
	}

	public static String fileName(String version) {
		return "youtube-" + version + ".apk";
	}

	public static Path verify(Path apkDir, String version, String expectedMd5) {
		return verify(apkDir, version, expectedMd5, null);
	}

	/** Like {@link #verify(Path, String, String)}, hashing through {@code cache} when given. */
	public static Path verify(Path apkDir, String version, String expectedMd5, Md5Cache cache) {
		Path apk = apkDir.resolve(fileName(version));
		if (!Files.isRegularFile(apk)) {
			String message = "Missing " + fileName(version) + " in " + apkDir;
			Optional<String> candidate = candidate(apkDir, version);
			if (candidate.isPresent()) {
				message += "; found " + candidate.get() + ", rename it to " + fileName(version);
			}
			throw new GradleException(message);
		}
		String actual;
		try {
			actual = cache != null ? cache.md5(apk) : Md5Cache.compute(apk);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not hash " + apk, e);
		}
		if (!actual.equalsIgnoreCase(expectedMd5)) {
			throw new GradleException(fileName(version) + " has MD5 " + actual + ", expected " + expectedMd5
					+ " for YouTube " + version);
		}
		return apk;
	}

	private static Optional<String> candidate(Path apkDir, String version) {
		if (!Files.isDirectory(apkDir)) return Optional.empty();
		try (Stream<Path> files = Files.list(apkDir)) {
			return files.map(p -> p.getFileName().toString())
					.filter(name -> name.contains(version) && name.endsWith(".apk"))
					.sorted()
					.findFirst();
		} catch (IOException e) {
			return Optional.empty();
		}
	}
}
