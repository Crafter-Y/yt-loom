package ytloom.build.bundle;

import org.junit.jupiter.api.Test;
import ytloom.build.ext.ProjectPrefix;
import ytloom.runtime.LoomPatchRuntime;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.LoomDataCodec;

import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
		Path dir = Files.createTempDirectory(Files.createDirectories(Path.of("build/bundle-test")), prefix.id());
		Path data = dir.resolve("data");
		Path catalog = data.resolve(LoomDataCodec.catalogPath(prefix.id()));
		Files.createDirectories(catalog.getParent());
		try (Writer w = Files.newBufferedWriter(catalog)) {
			LoomDataCodec.writeCatalog(new Catalog(prefix.id(), List.of("1.0.0"), PatchClassGeneratorTest.catalog().patches()), w);
		}
		Path out = dir.resolve("bundle.rvp");
		BundleWriter.write(BackendSpec.REVANCED, prefix, data, List.of(runtimeJar()), INFO, out);
		return out;
	}

	static List<String> entries(Path jar) throws Exception {
		try (JarFile file = new JarFile(jar.toFile())) {
			return file.stream().map(e -> e.getName()).collect(Collectors.toList());
		}
	}

	@Test
	void bundleLayout() throws Exception {
		ProjectPrefix prefix = ProjectPrefix.of("com.example", "test");
		Path bundle = bundle(prefix);
		List<String> entries = entries(bundle);
		assertTrue(entries.contains("classes.dex"), entries.toString());
		assertTrue(entries.contains("loom/" + prefix.id() + "/catalog.txt"), entries.toString());
		assertTrue(entries.contains(prefix.pkg() + "/pt/LoomPatchRuntime.class"), entries.toString());
		assertTrue(entries.contains(prefix.pkg() + "/LoomPatches.class"), entries.toString());
		List<String> outside = entries.stream().filter(e -> e.endsWith(".class") && !e.startsWith(prefix.pkg() + "/")).toList();
		assertEquals(List.of(), outside);
		assertEquals("META-INF/MANIFEST.MF", entries.get(0));
		List<String> rest = entries.subList(1, entries.size());
		assertEquals(rest.stream().sorted().toList(), rest, "entries after the manifest are sorted");
		try (JarFile file = new JarFile(bundle.toFile())) {
			var attributes = file.getManifest().getMainAttributes();
			assertEquals("hide-ads", attributes.getValue("Name"));
			assertEquals("22.0.1", attributes.getValue("Patcher-Version"));
			assertEquals("GPL-3.0-only", attributes.getValue("License"));
			assertNotNull(attributes.getValue("Timestamp"));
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
