package ytloom.gradle.mappings;

import org.gradle.api.GradleException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Release assets in a local folder: a yt-re checkout (uses {@code build/release-assets}) or the assets folder itself. */
public final class LocalMappingsSource implements MappingsSource {
	private final Path dir;

	public LocalMappingsSource(Path dir) {
		this.dir = dir;
	}

	private Path assetsDir() {
		Path checkoutAssets = dir.resolve("build").resolve("release-assets");
		return Files.isDirectory(checkoutAssets) ? checkoutAssets : dir;
	}

	/** The single build whose metadata the folder holds; used when no build is pinned. */
	public MappingsBuild availableBuild() {
		List<Path> metadata;
		try (Stream<Path> files = Files.isDirectory(assetsDir()) ? Files.list(assetsDir()) : Stream.empty()) {
			metadata = files.filter(p -> {
				String name = p.getFileName().toString();
				return name.startsWith("yt-mappings-") && name.endsWith(".json");
			}).sorted().toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		if (metadata.isEmpty()) throw missingAssets("no yt-mappings-*.json in " + assetsDir());
		if (metadata.size() > 1) {
			throw new GradleException("Several mappings builds in " + assetsDir() + " (" + metadata.stream()
					.map(p -> p.getFileName().toString()).toList() + "); pin one with ytLoom.mappings");
		}
		return ReleaseMetadata.read(metadata.getFirst()).mappings();
	}

	@Override
	public ReleaseMetadata metadata(MappingsBuild build) {
		return ReleaseMetadata.read(require(assetsDir().resolve(MappingsSource.metadataName(build))));
	}

	@Override
	public Path asset(MappingsBuild build, String classifier) {
		return require(assetsDir().resolve(MappingsSource.assetName(build, classifier)));
	}

	private Path require(Path file) {
		if (!Files.isRegularFile(file)) throw missingAssets("missing " + file);
		return file;
	}

	private GradleException missingAssets(String detail) {
		return new GradleException("Mappings assets not found (" + detail + "). Run ./gradlew buildReleaseAssets in " + dir);
	}
}
