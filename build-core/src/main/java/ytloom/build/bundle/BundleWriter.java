package ytloom.build.bundle;

import ytloom.build.ApiNames;
import ytloom.build.ClassFiles;
import ytloom.build.LoomDataWriter;
import ytloom.build.dex.Dexer;
import ytloom.build.ext.ProjectPrefix;
import ytloom.build.ext.Relocator;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.LoomDataCodec;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

/**
 * Writes a patch bundle: the patch code (backend runtime and yt-loom's resource API relocated under the project
 * package, resource transforms under their own names), the generated {@code LoomPatches}, the data, a
 * {@code classes.dex} of all classes (what the Android managers load) and a manifest. Entries are sorted and carry a
 * fixed time, so only the {@code Timestamp} attribute varies.
 */
public final class BundleWriter {
	/** 1980-02-01, the earliest time a zip entry stores exactly. */
	private static final long FIXED_TIME = 315_532_800_000L + 31L * 24 * 3600 * 1000;

	private BundleWriter() {
	}

	/** @param apiJar yt-loom's api (folder or jar); its {@code ytloom/api/res/} classes are shipped for transforms */
	public static void write(BackendSpec backend, ProjectPrefix prefix, Path dataDir, List<Path> runtimeJars, Path apiJar,
			BundleInfo info, Path outFile) {
		try {
			Map<String, byte[]> classes = patchCode(prefix, dataDir, runtimeJars, apiJar);
			classes.put(PatchClassGenerator.className(prefix), PatchClassGenerator.generate(prefix, readCatalog(dataDir, prefix), backend));
			Map<String, byte[]> entries = new TreeMap<>();
			classes.forEach((name, bytes) -> entries.put(name + ".class", bytes));
			entries.putAll(dataEntries(dataDir));
			entries.put("classes.dex", Dexer.dex(classes, null));
			writeJar(outFile, manifest(info), entries);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not write the bundle " + outFile, e);
		}
	}

	/** Backend runtime and resource API relocated under the project package, transforms as the data dir holds them. */
	private static Map<String, byte[]> patchCode(ProjectPrefix prefix, Path dataDir, List<Path> runtimeJars, Path apiJar) {
		Map<String, byte[]> patchCode = new TreeMap<>(ClassFiles.read(runtimeJars));
		ClassFiles.read(List.of(apiJar), name -> name.startsWith(ApiNames.RES_PACKAGE)).forEach(patchCode::putIfAbsent);
		ClassFiles.read(List.of(dataDir.resolve(LoomDataWriter.TRANSFORMS_DIR))).forEach(patchCode::putIfAbsent);
		return new TreeMap<>(Relocator.relocate(patchCode, Map.of(
				PatchClassGenerator.RUNTIME_PACKAGE, prefix.patchRuntime(),
				ApiNames.PACKAGE, prefix.api())));
	}

	private static Catalog readCatalog(Path dataDir, ProjectPrefix prefix) throws IOException {
		try (Reader reader = Files.newBufferedReader(dataDir.resolve(LoomDataCodec.catalogPath(prefix.id())))) {
			return LoomDataCodec.readCatalog(reader);
		}
	}

	/** Every data file by its path in the data dir, except the transforms, which ship as classes. */
	private static Map<String, byte[]> dataEntries(Path dataDir) throws IOException {
		Path transforms = dataDir.resolve(LoomDataWriter.TRANSFORMS_DIR);
		Map<String, byte[]> entries = new TreeMap<>();
		try (Stream<Path> files = Files.walk(dataDir)) {
			for (Path file : files.filter(f -> Files.isRegularFile(f) && !f.startsWith(transforms)).toList()) {
				entries.put(dataDir.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
			}
		}
		return entries;
	}

	/** The manifest first, then the entries in their (sorted) order, all with {@link #FIXED_TIME}. */
	private static void writeJar(Path outFile, Manifest manifest, Map<String, byte[]> entries) throws IOException {
		Files.createDirectories(outFile.toAbsolutePath().getParent());
		try (OutputStream out = Files.newOutputStream(outFile); JarOutputStream jar = new JarOutputStream(out)) {
			JarEntry manifestEntry = new JarEntry("META-INF/MANIFEST.MF");
			manifestEntry.setTime(FIXED_TIME);
			jar.putNextEntry(manifestEntry);
			manifest.write(jar);
			jar.closeEntry();
			for (Map.Entry<String, byte[]> e : entries.entrySet()) {
				JarEntry entry = new JarEntry(e.getKey());
				entry.setTime(FIXED_TIME);
				jar.putNextEntry(entry);
				jar.write(e.getValue());
				jar.closeEntry();
			}
		}
	}

	private static Manifest manifest(BundleInfo info) {
		Manifest manifest = new Manifest();
		Attributes a = manifest.getMainAttributes();
		a.put(Attributes.Name.MANIFEST_VERSION, "1.0");
		put(a, "Name", info.name());
		put(a, "Description", info.description());
		put(a, "Version", info.version());
		put(a, "Timestamp", Long.toString(Instant.now().toEpochMilli()));
		put(a, "Source", info.source());
		put(a, "Author", info.author());
		put(a, "Contact", info.contact());
		put(a, "Website", info.website());
		put(a, "License", info.license());
		put(a, "Patcher-Version", info.patcherVersion());
		return manifest;
	}

	private static void put(Attributes attributes, String name, String value) {
		attributes.putValue(name, value == null ? "" : value);
	}
}
