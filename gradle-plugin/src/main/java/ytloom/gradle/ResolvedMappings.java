package ytloom.gradle;

import ytloom.gradle.mappings.MappingsBuild;

import java.nio.file.Path;
import java.util.Map;

/**
 * What the setup resolved, for the tasks: the one mappings release, every configured version's snapshot and verified
 * APK, the named jar of the compile version, and the Android platform jar.
 *
 * @param mergedMappings        official, intermediary, named of the compile version (Tiny v2)
 * @param namedMappings         intermediary to named (Tiny v2)
 * @param intermediaryByVersion official to intermediary per configured version (Tiny v1)
 */
public record ResolvedMappings(String compileVersion, MappingsBuild mappingsBuild, Path mergedMappings,
							   Path namedMappings, Map<String, Path> intermediaryByVersion, Map<String, Path> apkByVersion,
							   Path namedJar, Path androidJar) {
}
