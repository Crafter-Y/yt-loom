package ytloom.gradle.mappings;

import ytloom.build.mappings.VersionMappings;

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
import java.util.zip.GZIPInputStream;

/** Unpacked release files in {@code <cacheRoot>/mappings}, keyed by content hash: local rebuilds keep their name. */
public final class MappingsCache {
	private final Path dir;

	public MappingsCache(Path cacheRoot) {
		this.dir = cacheRoot.resolve("mappings");
	}

	/** {@code gz} unpacked to {@code <hash>.tiny}. */
	public Path unpack(Path gz) {
		return create(dir.resolve(hash(gz) + ".tiny"), tmp -> {
			try (InputStream in = new GZIPInputStream(Files.newInputStream(gz))) {
				Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
			}
		});
	}

	/** Tiny v2 {@code official intermediary named} of one version, from files {@link #unpack} returned. */
	public Path merged(Path named, Path snapshot) {
		String name = "merged-" + stem(named) + "-" + stem(snapshot) + ".tiny";
		return create(dir.resolve(name), tmp -> VersionMappings.writeMerged(named, snapshot, tmp));
	}

	private interface Writer {
		void write(Path tmp) throws IOException;
	}

	/** Writes {@code target} through a temp file moved in atomically, so concurrent builds never see half a file. */
	private static Path create(Path target, Writer writer) {
		if (Files.isRegularFile(target)) return target;
		try {
			Files.createDirectories(target.getParent());
			Path tmp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
			try {
				writer.write(tmp);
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
			throw new UncheckedIOException("Could not write the mappings file " + target, e);
		}
	}

	private static String stem(Path file) {
		String name = file.getFileName().toString();
		return name.substring(0, name.lastIndexOf('.'));
	}

	/** First 16 hex digits of the file's SHA-256. */
	private static String hash(Path file) {
		try (DigestInputStream in = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("SHA-256"))) {
			in.transferTo(OutputStream.nullOutputStream());
			return HexFormat.of().formatHex(in.getMessageDigest().digest()).substring(0, 16);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not hash " + file, e);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
