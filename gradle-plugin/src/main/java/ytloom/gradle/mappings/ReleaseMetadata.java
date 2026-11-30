package ytloom.gradle.mappings;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.gradle.api.GradleException;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** The {@code yt-mappings-<build>.json} asset of a mappings release (schema 2: one release for every version). */
public record ReleaseMetadata(MappingsBuild mappings, Map<String, String> apkMd5ByVersion) {
	public static final int SCHEMA = 2;

	public static ReleaseMetadata read(Path json) {
		JsonObject root;
		try (Reader reader = Files.newBufferedReader(json)) {
			root = JsonParser.parseReader(reader).getAsJsonObject();
		} catch (IOException | RuntimeException e) {
			throw new GradleException("Could not read mappings metadata " + json + ": " + e.getMessage(), e);
		}
		int schema = root.has("schemaVersion") ? root.get("schemaVersion").getAsInt() : -1;
		if (schema != SCHEMA) {
			throw new GradleException("Unsupported schemaVersion " + schema + " in " + json + "; this yt-loom reads schema "
					+ SCHEMA + ", which yt-re releases named after their newest version (e.g. 20.40.45+build.1) use");
		}
		try {
			Map<String, String> md5s = new TreeMap<>();
			for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("versions").entrySet()) {
				md5s.put(entry.getKey(), entry.getValue().getAsJsonObject().get("apkMd5").getAsString());
			}
			return new ReleaseMetadata(MappingsBuild.parse(root.get("mappings").getAsString()), Map.copyOf(md5s));
		} catch (RuntimeException e) {
			throw new GradleException("Malformed mappings metadata " + json + ": " + e.getMessage(), e);
		}
	}

}
