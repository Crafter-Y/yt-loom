package ytloom.build.res;

import ytloom.build.LoomBuildException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Finds the SDK's {@code aapt2}, which reads APK resource tables. */
public final class Aapt2 {
	private Aapt2() {
	}

	/** @param androidJar {@code <sdk>/platforms/android-<N>/android.jar} */
	public static Path locate(Path androidJar) {
		Path sdk = androidJar.toAbsolutePath().getParent().getParent().getParent();
		Path buildTools = sdk.resolve("build-tools");
		Optional<Path> found = Optional.empty();
		if (Files.isDirectory(buildTools)) {
			try (Stream<Path> dirs = Files.list(buildTools)) {
				found = dirs.sorted(Comparator.comparing((Path p) -> p.getFileName().toString(), Aapt2::compareVersions).reversed())
						.map(Aapt2::executable)
						.flatMap(Optional::stream)
						.findFirst();
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
		return found.orElseThrow(() -> new LoomBuildException(List.of("aapt2 not found in " + buildTools
				+ " (Android SDK " + sdk + "). Install build tools with: sdkmanager \"build-tools;35.0.0\"")));
	}

	private static Optional<Path> executable(Path dir) {
		for (String name : List.of("aapt2.exe", "aapt2")) {
			Path file = dir.resolve(name);
			if (Files.isRegularFile(file)) return Optional.of(file);
		}
		return Optional.empty();
	}

	/** Numeric parts first; a release ranks above its previews ({@code 35.0.0 > 35.0.0-rc3}). */
	static int compareVersions(String a, String b) {
		String[] pa = a.split("-", 2);
		String[] pb = b.split("-", 2);
		String[] na = pa[0].split("\\.");
		String[] nb = pb[0].split("\\.");
		for (int i = 0; i < Math.max(na.length, nb.length); i++) {
			int c = Integer.compare(number(na, i), number(nb, i));
			if (c != 0) return c;
		}
		return Boolean.compare(pa.length == 1, pb.length == 1);
	}

	private static int number(String[] parts, int i) {
		if (i >= parts.length) return 0;
		try {
			return Integer.parseInt(parts[i]);
		} catch (NumberFormatException e) {
			return -1;
		}
	}
}
