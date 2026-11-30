package ytloom.gradle.mappings;

import org.gradle.api.GradleException;

import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Where a mappings release comes from. */
public interface MappingsSource {
	ReleaseMetadata metadata(MappingsBuild build);

	/** The release file with this classifier, e.g. {@code named-20.21.37}. */
	Path asset(MappingsBuild build, String classifier);

	/** The named mappings of {@code compileVersion} and a snapshot for each of {@code versions}. */
	default ReleaseFiles fetch(MappingsBuild build, String compileVersion, Collection<String> versions) {
		ReleaseMetadata metadata = metadata(build);
		checkVersions(metadata, versions);
		Map<String, Path> intermediaries = new LinkedHashMap<>();
		for (String version : versions) intermediaries.put(version, asset(build, "intermediary-" + version));
		return new ReleaseFiles(metadata, asset(build, "named-" + compileVersion), Map.copyOf(intermediaries));
	}

	static String metadataName(MappingsBuild build) {
		return "yt-mappings-" + build + ".json";
	}

	static String assetName(MappingsBuild build, String classifier) {
		return "yt-mappings-" + build + "-" + classifier + ".tiny.gz";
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
