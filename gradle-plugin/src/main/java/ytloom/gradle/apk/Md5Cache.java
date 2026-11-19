package ytloom.gradle.apk;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Properties;

/**
 * MD5 sums of large files (APKs), remembered in {@code <cacheRoot>/apk-md5.properties} by absolute path, size and
 * last-modified time, so later builds don't re-hash an unchanged APK.
 */
public final class Md5Cache {
	private static final Object LOCK = new Object();
	private final Path file;

	public Md5Cache(Path cacheRoot) {
		this.file = cacheRoot.resolve("apk-md5.properties");
	}

	public String md5(Path path) {
		try {
			Path absolute = path.toAbsolutePath().normalize();
			String stamp = Files.size(absolute) + ":" + Files.getLastModifiedTime(absolute).toMillis();
			String key = absolute.toString();
			synchronized (LOCK) {
				Properties properties = load();
				String stored = properties.getProperty(key);
				if (stored != null && stored.startsWith(stamp + ":")) {
					return stored.substring(stamp.length() + 1);
				}
				String md5 = compute(absolute);
				properties.setProperty(key, stamp + ":" + md5);
				try {
					store(properties);
				} catch (IOException e) {
					// Only a cache: another build may hold the file (Windows); the sum is still right, hash again next time.
				}
				return md5;
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not hash " + path, e);
		}
	}

	public static String compute(Path path) throws IOException {
		MessageDigest digest;
		try {
			digest = MessageDigest.getInstance("MD5");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
		try (InputStream in = new DigestInputStream(Files.newInputStream(path), digest)) {
			in.transferTo(OutputStream.nullOutputStream());
		}
		return HexFormat.of().formatHex(digest.digest());
	}

	private Properties load() throws IOException {
		Properties properties = new Properties();
		if (Files.isRegularFile(file)) {
			try (InputStream in = Files.newInputStream(file)) {
				properties.load(in);
			} catch (IllegalArgumentException e) {
				// A damaged cache is only a cache: start over.
				properties.clear();
			}
		}
		return properties;
	}

	private void store(Properties properties) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = Files.createTempFile(file.getParent(), "apk-md5", ".tmp");
		try {
			try (OutputStream out = Files.newOutputStream(tmp)) {
				properties.store(out, "yt-loom APK checksums: path = size:mtime:md5");
			}
			try {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(tmp);
		}
	}
}
