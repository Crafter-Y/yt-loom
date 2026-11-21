package ytloom.build;

import ytloom.build.res.ProjectResources;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.LoomDataCodec;
import ytloom.runtime.data.ResourceIndex;
import ytloom.runtime.data.VersionData;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Writes the data dir that {@code buildLoomData} produces and the bundle writer packs: the patch-time data at the
 * paths of {@link LoomDataCodec}, plus the resource transforms' class files under {@link #TRANSFORMS_DIR}.
 */
public final class LoomDataWriter {
	/** Folder of the data dir holding transform class files; the bundle ships them as classes, not as data. */
	public static final String TRANSFORMS_DIR = "transforms/";

	private final Path outDir;
	private final String prefixId;

	public LoomDataWriter(Path outDir, String prefixId) {
		this.outDir = outDir;
		this.prefixId = prefixId;
	}

	public void writeCatalog(Catalog catalog) {
		try (Writer w = Files.newBufferedWriter(createParents(LoomDataCodec.catalogPath(prefixId)))) {
			LoomDataCodec.writeCatalog(catalog, w);
		} catch (IOException e) {
			throw failed(e);
		}
	}

	public void writeVersion(VersionData data, byte[] extensionDex) {
		try {
			try (Writer w = Files.newBufferedWriter(createParents(LoomDataCodec.versionPath(prefixId, data.version())))) {
				LoomDataCodec.writeVersion(data, w);
			}
			Files.write(createParents(LoomDataCodec.extensionDexPath(prefixId, data.version())), extensionDex);
		} catch (IOException e) {
			throw failed(e);
		}
	}

	/** Copies the project's resources under {@link LoomDataCodec#resRoot} and writes their index; nothing if there are none. */
	public void writeResources(ProjectResources resources, Path resDir) {
		if (resources.isEmpty()) return;
		try {
			Path root = outDir.resolve(LoomDataCodec.resRoot(prefixId));
			for (String path : resources.allPaths()) {
				Path target = root.resolve(path);
				Files.createDirectories(target.getParent());
				Files.copy(ProjectResources.source(resDir, path), target);
			}
			try (Writer w = Files.newBufferedWriter(createParents(LoomDataCodec.resourceIndexPath(prefixId)))) {
				LoomDataCodec.writeResourceIndex(new ResourceIndex(resources.filePaths(), resources.valuePaths()), w);
			}
		} catch (IOException e) {
			throw failed(e);
		}
	}

	/** @param transformClasses internal name → class file, already relocated */
	public void writeTransforms(Map<String, byte[]> transformClasses) {
		try {
			for (Map.Entry<String, byte[]> e : transformClasses.entrySet()) {
				Files.write(createParents(TRANSFORMS_DIR + e.getKey() + ".class"), e.getValue());
			}
		} catch (IOException e) {
			throw failed(e);
		}
	}

	private Path createParents(String relative) throws IOException {
		Path file = outDir.resolve(relative);
		Files.createDirectories(file.getParent());
		return file;
	}

	private UncheckedIOException failed(IOException e) {
		return new UncheckedIOException("Could not write yt-loom data to " + outDir, e);
	}
}
