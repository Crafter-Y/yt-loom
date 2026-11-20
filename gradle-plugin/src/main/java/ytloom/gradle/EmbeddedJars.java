package ytloom.gradle;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The jars the plugin carries inside itself ({@code ytloom/embedded/<module>.jar}): the api consumers compile
 * against and the patch-time runtimes that go into bundles. Extracted once per content into the global cache.
 */
public final class EmbeddedJars {
	public static final String API = "api";
	public static final String PATCH_RUNTIME = "patch-runtime";
	public static final String RUNTIME_REVANCED = "runtime-revanced";
	public static final String RUNTIME_MORPHE = "runtime-morphe";

	private EmbeddedJars() {
	}

	/** @return {@code <cacheRoot>/embedded/<module>-<hash>.jar}, written if absent */
	public static Path extract(Path cacheRoot, String module) {
		byte[] bytes = resource("ytloom/embedded/" + module + ".jar");
		Path target = cacheRoot.resolve("embedded").resolve(module + "-" + hash(bytes) + ".jar");
		if (Files.isRegularFile(target)) return target;
		try {
			Files.createDirectories(target.getParent());
			Path tmp = Files.createTempFile(target.getParent(), module, ".tmp");
			try {
				Files.write(tmp, bytes);
				try {
					Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
				} catch (AtomicMoveNotSupportedException e) {
					Files.move(tmp, target);
				} catch (IOException e) {
					if (!Files.isRegularFile(target)) throw e; // a concurrent build wrote the same content
				}
			} finally {
				Files.deleteIfExists(tmp);
			}
			return target;
		} catch (IOException e) {
			throw new UncheckedIOException("Could not extract yt-loom's " + module + " jar to " + target, e);
		}
	}

	/** The plugin's own version, which is also the version of the api module it installs. */
	public static String pluginVersion() {
		return new String(resource("ytloom/embedded/version.txt"), StandardCharsets.UTF_8).trim();
	}

	private static byte[] resource(String path) {
		try (InputStream in = EmbeddedJars.class.getClassLoader().getResourceAsStream(path)) {
			if (in == null) throw new IllegalStateException("yt-loom plugin is missing its resource " + path);
			return in.readAllBytes();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String hash(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).substring(0, 16);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
