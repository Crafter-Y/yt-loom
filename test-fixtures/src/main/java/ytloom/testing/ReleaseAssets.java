package ytloom.testing;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.zip.GZIPOutputStream;

/** Writes a yt-re mappings release as its assets folder: {@code yt-mappings-<build>.json} and gzipped Tiny files. */
public final class ReleaseAssets {
	private ReleaseAssets() {
	}

	/** Writes the metadata and, per classifier ({@code named-<v>}, {@code intermediary-<v>}), its Tiny text gzipped. */
	public static Path write(Path dir, String build, Map<String, String> apkMd5ByVersion, Map<String, String> tinyByClassifier) {
		try {
			Files.createDirectories(dir);
			Files.writeString(dir.resolve("yt-mappings-" + build + ".json"), metadata(build, apkMd5ByVersion));
			for (Map.Entry<String, String> tiny : tinyByClassifier.entrySet()) {
				Path file = dir.resolve("yt-mappings-" + build + "-" + tiny.getKey() + ".tiny.gz");
				try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
					out.write(tiny.getValue().getBytes(StandardCharsets.UTF_8));
				}
			}
			return dir;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String metadata(String build, Map<String, String> apkMd5ByVersion) {
		String versions = new TreeMap<>(apkMd5ByVersion).entrySet().stream()
				.map(e -> "    \"" + e.getKey() + "\": { \"apkMd5\": \"" + e.getValue() + "\" }")
				.collect(Collectors.joining(",\n"));
		return "{\n  \"schemaVersion\": 2,\n  \"mappings\": \"" + build + "\",\n"
				+ "  \"package\": \"com.google.android.youtube\",\n  \"versions\": {\n" + versions + "\n  }\n}\n";
	}
}
