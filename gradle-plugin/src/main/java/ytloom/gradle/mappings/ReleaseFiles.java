package ytloom.gradle.mappings;

import java.nio.file.Path;
import java.util.Map;

/**
 * The local files of one mappings release.
 *
 * @param merged                official, intermediary, named (Tiny v2)
 * @param named                 intermediary to named (Tiny v2)
 * @param intermediaryByVersion official to intermediary snapshot per requested version (Tiny v1)
 */
public record ReleaseFiles(ReleaseMetadata metadata, Path merged, Path named, Map<String, Path> intermediaryByVersion) {
}
