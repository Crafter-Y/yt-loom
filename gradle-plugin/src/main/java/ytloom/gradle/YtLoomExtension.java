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

/** The {@code ytLoom { }} block. */
public abstract class YtLoomExtension {
	/** Folder holding {@code youtube-<version>.apk} for every configured version; default the project directory. */
	public abstract DirectoryProperty getApkDir();

	public abstract ListProperty<String> getVersions();

	/** Version whose named jar is on the compile classpath; defaults to the newest configured version. */
	public abstract Property<String> getCompileVersion();

	/** Optional pinned mappings build, e.g. {@code 20.21.37+build.12}. */
	public abstract Property<String> getMappings();

	/** Optional local yt-re checkout or release-assets folder, used instead of the Maven repository. */
	public abstract DirectoryProperty getMappingsSource();

	/**
	 * Maven repository URL with the {@code com.github.Crafter-Y.yt-re:yt-mappings} module; default yt-re's GitHub
	 * Packages, which needs {@code ytLoom.githubToken}.
	 */
	public abstract Property<String> getMappingsRepository();

	/** Android platform whose {@code android.jar} goes on {@code compileOnly}; default 35. */
	public abstract Property<Integer> getCompileSdk();

	/**
	 * Prefix the names of resources in {@code src/main/res} should start with, so bundles do not clash; a name without
	 * it is a build warning. Default: the project name lowercased, other characters than a-z and 0-9 as {@code _},
	 * plus {@code _}.
	 */
	public abstract Property<String> getResourcePrefix();

	/** Folder patchRevanced and patchMorphe write the patched APKs to; default {@link #getApkDir()}. */
	public abstract DirectoryProperty getPatchOutputDir();

	/** Keystore patchRevanced signs with; default ReVanced's: {@code <patched APK name>.keystore} next to the APK. */
	public abstract RegularFileProperty getRevancedKeystore();

	/** Keystore patchMorphe signs with; default Morphe's: {@code morphe.keystore} in the data folder next to its CLI. */
	public abstract RegularFileProperty getMorpheKeystore();

	/** Set by the plugin after evaluation; consumed by later tasks. Not for build scripts to set. */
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
				throw new GradleException("ytLoom.mappings must look like <version>+build.<N> (e.g. 20.21.37+build.12), got: " + mappings);
			}
		}
	}
}
