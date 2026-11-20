package ytloom.build;

import ytloom.build.ext.ProjectPrefix;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Everything the data builder needs.
 *
 * @param classRoots   the project's compiled classes (folders or jars)
 * @param runtimeJars  the project's runtime dependencies, shipped relocated in the extension
 * @param apiJar       yt-loom's api (folder or jar); its non-annotation classes are shipped relocated
 * @param androidJar   platform library for remapping and D8; null only in tests
 * @param snapshots    Tiny v1 {@code official intermediary} per version
 */
public record LoomBuildInput(ProjectPrefix prefix, String projectName, String projectDescription, List<String> versions,
		String compileVersion, List<Path> classRoots, List<Path> runtimeJars, Path apiJar, Path namedJar, Path androidJar,
		Path namedV2, Map<String, Path> snapshots, Map<String, Path> apks) {
}
