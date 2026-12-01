package ytloom.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import ytloom.gradle.mappings.MappingsBuild;
import ytloom.gradle.mappings.MavenMappingsSource;

import java.util.List;
import java.util.Locale;

public abstract class YtLoomExtension {
	public abstract DirectoryProperty getApkDir();

	public abstract ListProperty<String> getVersions();

	public abstract Property<String> getCompileVersion();

	public abstract Property<String> getMappings();

	public abstract DirectoryProperty getMappingsSource();

	public abstract Property<String> getMappingsRepository();

	public abstract Property<Integer> getCompileSdk();

	public abstract Property<String> getResourcePrefix();

	public abstract DirectoryProperty getPatchOutputDir();

	public abstract RegularFileProperty getRevancedKeystore();

	public abstract RegularFileProperty getMorpheKeystore();

	public abstract Property<ResolvedMappings> getResolved();

	public YtLoomExtension() {
		getCompileVersion().convention(getVersions().map(versions -> versions.isEmpty() ? null : YoutubeVersion.newest(versions)));
		getMappingsRepository().convention(MavenMappingsSource.GITHUB_PACKAGES);
		getCompileSdk().convention(35);
	}

	static String defaultResourcePrefix(String projectName) {
		return projectName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_") + "_";
	}

	public static void validate(YtLoomExtension extension) {
		List<String> versions = extension.getVersions().getOrElse(List.of());
		if (versions.isEmpty()) {
			throw new GradleException("ytLoom.versions is empty; list the YouTube versions to support, e.g. versions = [\"20.21.37\"]");
		}
		for (String version : versions) {
			try {
				YoutubeVersion.parse(version);
			} catch (IllegalArgumentException e) {
				throw new GradleException("ytLoom.versions: " + e.getMessage());
			}
		}
		String compileVersion = extension.getCompileVersion().get();
		if (!versions.contains(compileVersion)) {
			throw new GradleException("ytLoom.compileVersion " + compileVersion + " is not one of the configured versions: "
					+ String.join(", ", versions));
		}
		if (extension.getMappings().isPresent()) {
			String mappings = extension.getMappings().get();
			if (!MappingsBuild.isValid(mappings)) {
				throw new GradleException("ytLoom.mappings must look like <version>+build.<N> (e.g. 20.40.45+build.1), got: " + mappings);
			}
		}
	}
}
