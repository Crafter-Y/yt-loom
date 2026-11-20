package ytloom.gradle.jar;

import ytre.namedjar.NamedJar;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Global cache of publicized named jars:
 * {@code <cacheRoot>/<version>/<apkMd5>-<mappingsHash>/youtube-<version>-named.jar}.
 *
 * <p>Several builds (IDE sync and terminal) may fill the same entry at once: each builds into its own temp file next
 * to the target and moves it in atomically; the loser drops its copy. Only the final file name counts as a hit.
 */
public final class NamedJarCache {
	private static final long STALE_TEMP_MILLIS = 3600_000L;

	private final Path cacheRoot;
	private final Consumer<String> log;
	private final Builder builder;

	/** The APK to named jar step; yt-re's library in production, replaceable in tests. */
	interface Builder {
		void build(Path apk, Path mergedMappings, Path outputJar) throws IOException;
	}

	public NamedJarCache(Path cacheRoot) {
		this(cacheRoot, message -> { });
	}

	public NamedJarCache(Path cacheRoot, Consumer<String> log) {
		this(cacheRoot, log, (apk, mappings, out) -> NamedJar.build(apk, mappings, "official", "named", out));
	}

	NamedJarCache(Path cacheRoot, Consumer<String> log, Builder builder) {
		this.cacheRoot = cacheRoot;
		this.log = log;
		this.builder = builder;
	}

	public Path get(String version, String apkMd5, Path apk, Path mergedMappings) {
		String fileName = "youtube-" + version + "-named.jar";
		Path entry = cacheRoot.resolve(version).resolve(apkMd5 + "-" + mappingsHash(mergedMappings));
		Path target = entry.resolve(fileName);
		if (Files.isRegularFile(target)) return target;

		try {
			Files.createDirectories(entry);
			deleteStaleTemps(entry);
			String id = UUID.randomUUID().toString().replace("-", "");
			// One folder per build: the library keeps its intermediate jars next to its output, and a killed build's
			// leftovers then go as one stale folder.
			Path work = Files.createDirectory(entry.resolve(id + ".tmp"));
			Path raw = work.resolve("raw.jar");
			Path tmp = work.resolve(fileName);
			try {
				log.accept("Building named jar for YouTube " + version + " (once per APK and mappings build)");
				try {
					builder.build(apk, mergedMappings, raw);
				} catch (OutOfMemoryError e) {
					throw new IllegalStateException("Ran out of memory building the named jar of " + apk
							+ "; give the Gradle daemon more heap, e.g. org.gradle.jvmargs=-Xmx2G in gradle.properties", e);
				} catch (IOException | RuntimeException e) {
					throw new IllegalStateException("yt-re's named-jar library failed for " + apk + ": " + e.getMessage(), e);
				}
				Publicizer.publicize(raw, tmp);
				Files.delete(raw);
				if (Files.isRegularFile(target)) return target;
				try {
					Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
				} catch (FileAlreadyExistsException e) {
					// Another build finished first; its jar is identical.
				} catch (AtomicMoveNotSupportedException e) {
					try {
						Files.move(tmp, target);
					} catch (FileAlreadyExistsException ignored) {
						// as above
					}
				} catch (IOException e) {
					// Windows reports a lost race as access denied rather than "already exists".
					if (!Files.isRegularFile(target)) throw e;
				}
				return target;
			} finally {
				deleteRecursively(work);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not build the named jar " + target, e);
		}
	}

	/** First 16 hex digits of the SHA-256 of the merged mappings file. */
	public static String mappingsHash(Path mergedMappings) {
		try (InputStream in = new DigestInputStream(Files.newInputStream(mergedMappings), sha256())) {
			MessageDigest digest = ((DigestInputStream) in).getMessageDigest();
			in.transferTo(OutputStream.nullOutputStream());
			return HexFormat.of().formatHex(digest.digest()).substring(0, 16);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not hash " + mergedMappings, e);
		}
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void deleteStaleTemps(Path entry) throws IOException {
		long now = System.currentTimeMillis();
		try (Stream<Path> files = Files.list(entry)) {
			for (Path file : (Iterable<Path>) files::iterator) {
				if (!file.getFileName().toString().endsWith(".tmp")) continue;
				try {
					if (now - Files.getLastModifiedTime(file).toMillis() > STALE_TEMP_MILLIS) deleteRecursively(file);
				} catch (IOException ignored) {
					// Held by another process; leave it.
				}
			}
		}
	}

	private static void deleteRecursively(Path path) throws IOException {
		if (!Files.exists(path)) return;
		try (Stream<Path> walk = Files.walk(path)) {
			for (Path p : (Iterable<Path>) walk.sorted(Comparator.reverseOrder())::iterator) {
				Files.deleteIfExists(p);
			}
		}
	}
}
