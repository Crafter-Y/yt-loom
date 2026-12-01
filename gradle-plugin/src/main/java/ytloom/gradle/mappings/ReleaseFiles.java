package ytloom.gradle.mappings;

import java.nio.file.Path;
import java.util.Map;

public record ReleaseFiles(ReleaseMetadata metadata, Path named, Map<String, Path> intermediaryByVersion) {
}
