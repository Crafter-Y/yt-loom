package ytloom.gradle.mappings;

import java.nio.file.Path;
import java.util.Map;

/**
 * The downloaded files of one mappings release, still gzipped.
 *
 * @param named                 intermediary to named of the compile version (Tiny v2)
 * @param intermediaryByVersion official to intermediary snapshot per requested version (Tiny v1)
 */
public record ReleaseFiles(ReleaseMetadata metadata, Path named, Map<String, Path> intermediaryByVersion) {
}
