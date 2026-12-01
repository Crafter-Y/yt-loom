package ytloom.gradle;

import ytloom.gradle.mappings.MappingsBuild;

import java.nio.file.Path;
import java.util.Map;

public record ResolvedMappings(String compileVersion, MappingsBuild mappingsBuild, Path mergedMappings,
							   Path namedMappings, Map<String, Path> intermediaryByVersion, Map<String, Path> apkByVersion,
							   Map<String, String> apkMd5ByVersion,
							   Path namedJar, Path androidJar) {
}
