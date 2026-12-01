package ytloom.build;

import ytloom.build.ext.ProjectPrefix;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public record LoomBuildInput(ProjectPrefix prefix, String projectName, String projectDescription, List<String> versions,
		String compileVersion, List<Path> classRoots, List<Path> runtimeJars, Path apiJar, Path namedJar, Path androidJar,
		Path namedV2, Map<String, Path> snapshots, Map<String, Path> apks, Map<String, String> apkMd5s, Path resDir,
		String resourcePrefix, Path aapt2, Path resourceCacheDir) {
}
