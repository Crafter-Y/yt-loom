package ytloom.build.bundle;

import org.objectweb.asm.ClassReader;
import ytloom.build.LoomDataBuilder;
import ytloom.build.dex.Dexer;
import ytloom.build.ext.ProjectPrefix;
import ytloom.build.ext.Relocator;
import ytloom.build.model.ModelReader;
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
			Map<String, byte[]> patchCode = new TreeMap<>();
			for (Path jar : runtimeJars) {
				ModelReader.forEachClass(jar, bytes -> patchCode.putIfAbsent(new ClassReader(bytes).getClassName(), bytes));
			}
			ModelReader.forEachClass(apiJar, bytes -> {
				String name = new ClassReader(bytes).getClassName();
				if (name.startsWith("ytloom/api/res/")) patchCode.putIfAbsent(name, bytes);
			});
			Path transforms = dataDir.resolve(LoomDataBuilder.TRANSFORMS_DIR);
			ModelReader.forEachClass(transforms, bytes -> patchCode.putIfAbsent(new ClassReader(bytes).getClassName(), bytes));
			Map<String, byte[]> classes = new TreeMap<>(Relocator.relocate(patchCode, Map.of(
					PatchClassGenerator.RUNTIME_PACKAGE, prefix.pkg() + "/pt/",
					"ytloom/api/", prefix.pkg() + "/api/")));
			Catalog catalog;
			try (Reader reader = Files.newBufferedReader(dataDir.resolve(LoomDataCodec.catalogPath(prefix.id())))) {
				catalog = LoomDataCodec.readCatalog(reader);
			}
			classes.put(PatchClassGenerator.className(prefix), PatchClassGenerator.generate(prefix, catalog, backend));

			Map<String, byte[]> entries = new TreeMap<>();
			classes.forEach((name, bytes) -> entries.put(name + ".class", bytes));
			try (Stream<Path> files = Files.walk(dataDir)) {
				for (Path file : files.filter(f -> Files.isRegularFile(f) && !f.startsWith(transforms)).toList()) {
					entries.put(dataDir.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
				}
			}
			entries.put("classes.dex", Dexer.dex(classes, null));

			Files.createDirectories(outFile.toAbsolutePath().getParent());
			try (OutputStream out = Files.newOutputStream(outFile); JarOutputStream jar = new JarOutputStream(out)) {
				JarEntry manifestEntry = new JarEntry("META-INF/MANIFEST.MF");
				manifestEntry.setTime(FIXED_TIME);
				jar.putNextEntry(manifestEntry);
				manifest(info).write(jar);
				jar.closeEntry();
				for (Map.Entry<String, byte[]> e : entries.entrySet()) {
					JarEntry entry = new JarEntry(e.getKey());
					entry.setTime(FIXED_TIME);
					jar.putNextEntry(entry);
					jar.write(e.getValue());
					jar.closeEntry();
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not write the bundle " + outFile, e);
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
