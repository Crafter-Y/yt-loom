package ytloom.gradle.mappings;

import org.gradle.api.GradleException;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** Where a mappings release comes from. */
public interface MappingsSource {
	/** The release files for {@code build}, with a snapshot for each of {@code versions}. */
	ReleaseFiles fetch(MappingsBuild build, Collection<String> versions);

	static String metadataName(MappingsBuild build) {
		return "yt-mappings-" + build + ".json";
	}

	static String mergedName(MappingsBuild build) {
		return "yt-mappings-" + build + "-mergedv2.tiny";
	}

	static String namedName(MappingsBuild build) {
		return "yt-mappings-" + build + "-v2.tiny";
	}

	static String intermediaryName(String version) {
		return "intermediary-" + version + ".tiny";
	}

	/** Fails when a requested version has no snapshot in the release. */
	static void checkVersions(ReleaseMetadata metadata, Collection<String> versions) {
		List<String> missing = versions.stream().filter(v -> !metadata.apkMd5ByVersion().containsKey(v)).toList();
		if (!missing.isEmpty()) {
			String available = metadata.apkMd5ByVersion().keySet().stream().sorted().collect(Collectors.joining(", "));
			throw new GradleException("Mappings release " + metadata.mappings() + " has no snapshot for "
					+ String.join(", ", missing) + "; it contains: " + available);
		}
	}
}
