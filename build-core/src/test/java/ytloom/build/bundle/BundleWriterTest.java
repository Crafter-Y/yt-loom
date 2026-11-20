package ytloom.build.bundle;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import ytloom.build.ext.ProjectPrefix;
import ytloom.build.testing.Compiled;
import ytloom.runtime.LoomPatchRuntime;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.LoomDataCodec;

import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class BundleWriterTest {
	static final BundleInfo INFO = new BundleInfo("hide-ads", "Hides ads", "1.0", "https://example.com/src", "Someone",
			"someone@example.com", "https://example.com", "GPL-3.0-only", "22.0.1");

	static Path runtimeJar() throws Exception {
		return Path.of(LoomPatchRuntime.class.getProtectionDomain().getCodeSource().getLocation().toURI());
	}

	static Path bundle(ProjectPrefix prefix) throws Exception {
		return bundle(prefix, Map.of());
	}

	/** @param transforms internal name → class file, written to the data dir's {@code transforms/} */
	static Path bundle(ProjectPrefix prefix, Map<String, byte[]> transforms) throws Exception {
		Path dir = Files.createTempDirectory(Files.createDirectories(Path.of("build/bundle-test")), prefix.id());
		Path data = dir.resolve("data");
		Path catalog = data.resolve(LoomDataCodec.catalogPath(prefix.id()));
		Files.createDirectories(catalog.getParent());
		try (Writer w = Files.newBufferedWriter(catalog)) {
			LoomDataCodec.writeCatalog(new Catalog(prefix.id(), "test", List.of("1.0.0"), PatchClassGeneratorTest.catalog().patches(), false), w);
		}
		for (Map.Entry<String, byte[]> t : transforms.entrySet()) {
			Path file = data.resolve("transforms/" + t.getKey() + ".class");
			Files.createDirectories(file.getParent());
			Files.write(file, t.getValue());
		}
		Path out = dir.resolve("bundle.rvp");
		BundleWriter.write(BackendSpec.REVANCED, prefix, data, List.of(runtimeJar()), Compiled.apiClasses(), INFO, out);
		return out;
	}

	static List<String> entries(Path jar) throws Exception {
		try (JarFile file = new JarFile(jar.toFile())) {
			return file.stream().map(e -> e.getName()).collect(Collectors.toList());
		}
	}

	@Test
	void bundleHoldsPatchCodeDataAndDex() throws Exception {
		ProjectPrefix prefix = ProjectPrefix.of("com.example", "test");
		List<String> entries = entries(bundle(prefix));
		assertTrue(entries.contains("classes.dex"), entries.toString());
		assertTrue(entries.contains("loom/" + prefix.id() + "/catalog.txt"), entries.toString());
		assertTrue(entries.contains(prefix.pkg() + "/pt/LoomPatchRuntime.class"), entries.toString());
		assertTrue(entries.contains(prefix.pkg() + "/LoomPatches.class"), entries.toString());
	}

	@Test
	void manifestCarriesBundleInfo() throws Exception {
		try (JarFile file = new JarFile(bundle(ProjectPrefix.of("com.example", "test")).toFile())) {
			var attributes = file.getManifest().getMainAttributes();
			assertEquals("hide-ads", attributes.getValue("Name"));
			assertEquals("22.0.1", attributes.getValue("Patcher-Version"));
			assertEquals("GPL-3.0-only", attributes.getValue("License"));
			assertNotNull(attributes.getValue("Timestamp"));
		}
	}

	@Test
	void sameInputGivesSameEntries() throws Exception {
		ProjectPrefix prefix = ProjectPrefix.of("com.example", "test");
		assertEquals(contents(bundle(prefix)), contents(bundle(prefix)));
	}

	/** Every entry but the manifest (its Timestamp differs), with its time and bytes. */
	static List<String> contents(Path jar) throws Exception {
		List<String> out = new ArrayList<>();
		try (JarFile file = new JarFile(jar.toFile())) {
			for (JarEntry e : Collections.list(file.entries())) {
				if (e.getName().equals("META-INF/MANIFEST.MF")) continue;
				byte[] bytes = file.getInputStream(e).readAllBytes();
				out.add(e.getName() + " " + e.getTime() + " " + Arrays.hashCode(bytes));
			}
		}
		return out;
	}

	@Test
	void bundleHasTransformAndRelocatedApi() throws Exception {
		ProjectPrefix prefix = ProjectPrefix.of("com.example", "test");
		Map<String, byte[]> transform = Compiled.classes(Map.of("t.Rename", "package t;\nimport ytloom.api.res.*;\n"
				+ "@ResourceTransform public class Rename implements ResourceTransformer {\n"
				+ "\tpublic void apply(ResourceContext res) {}\n}\n"));

		Path bundle = bundle(prefix, transform);

		List<String> entries = entries(bundle);
		assertTrue(entries.contains("t/Rename.class"), entries.toString());
		assertTrue(entries.contains(prefix.pkg() + "/api/res/ResourceContext.class"), entries.toString());
		assertFalse(entries.stream().anyMatch(e -> e.startsWith("transforms/")), entries.toString());
		assertFalse(entries.stream().anyMatch(e -> e.startsWith("ytloom/api/")), entries.toString());
		try (JarFile file = new JarFile(bundle.toFile())) {
			ClassReader reader = new ClassReader(file.getInputStream(file.getJarEntry("t/Rename.class")).readAllBytes());
			assertEquals(List.of(prefix.pkg() + "/api/res/ResourceTransformer"), List.of(reader.getInterfaces()));
		}
	}

	@Test
	void twoBundlesDisjoint() throws Exception {
		Set<String> a = new HashSet<>(entries(bundle(new ProjectPrefix("a", "ytloom/p/a"))));
		Set<String> b = new HashSet<>(entries(bundle(new ProjectPrefix("b", "ytloom/p/b"))));
		a.retainAll(b);
		assertEquals(Set.of("META-INF/MANIFEST.MF", "classes.dex"), a);
	}
}
