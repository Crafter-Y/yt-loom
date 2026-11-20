package ytloom.runtime.data;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LoomDataCodecTest {
	@Test
	void catalogRoundTrip() throws IOException {
		Catalog catalog = new Catalog("com_example_x", "Example X", List.of("1.0.0", "1.1.0"), List.of(
				new PatchEntry("x", "Hide ads", "Tab\there,\nnewline and back\\slash", List.of("shared-0"), List.of("1.0.0", "1.1.0"), List.of()),
				new PatchEntry("shared-0", null, "", List.of(), List.of("1.1.0"), List.of())), false);
		StringWriter out = new StringWriter();
		LoomDataCodec.writeCatalog(catalog, out);
		assertEquals(catalog, LoomDataCodec.readCatalog(new StringReader(out.toString())));
		assertNull(LoomDataCodec.readCatalog(new StringReader(out.toString())).patches().get(1).name());
	}

	@Test
	void codecRoundTripWithTransformsAndRes() throws IOException {
		Catalog catalog = new Catalog("p", "Sample", List.of("1.0.0"), List.of(
				new PatchEntry("x", "Rename", "", List.of(), List.of("1.0.0"), List.of("t/Rename", "t/Other")),
				new PatchEntry("y", "Plain", "", List.of(), List.of("1.0.0"), List.of())), true);
		StringWriter out = new StringWriter();
		LoomDataCodec.writeCatalog(catalog, out);
		Catalog read = LoomDataCodec.readCatalog(new StringReader(out.toString()));
		assertEquals(catalog, read);
		assertTrue(read.hasResources());
		assertEquals("Sample", read.name());
		assertEquals(List.of("t/Rename", "t/Other"), read.patches().get(0).transforms());

		ResourceIndex index = new ResourceIndex(List.of("res/drawable/a.xml"), List.of("res/values/strings.xml", "res/values-de/strings.xml"));
		StringWriter resOut = new StringWriter();
		LoomDataCodec.writeResourceIndex(index, resOut);
		assertEquals("file\tres/drawable/a.xml\nvalues\tres/values/strings.xml\nvalues\tres/values-de/strings.xml\n", resOut.toString());
		assertEquals(index, LoomDataCodec.readResourceIndex(new StringReader(resOut.toString())));
		assertEquals("loom/p/res/", LoomDataCodec.resRoot("p"));
		assertEquals("loom/p/res.txt", LoomDataCodec.resourceIndexPath("p"));
	}

	@Test
	void versionRoundTrip() throws IOException {
		VersionData data = new VersionData("1.1.0",
				List.of("Lc;->b(Ld;)V", "Lf;->a()V"),
				List.of(new AccessEntry(AccessEntry.Kind.CLASS, "Lc;", null, null, true),
						new AccessEntry(AccessEntry.Kind.METHOD, "Lc;", "c", "()I", false),
						new AccessEntry(AccessEntry.Kind.FIELD, "Lc;", "a", "Ld;", false)),
				List.of(new FieldEntry("x", "Lc;", "$loom$p$M", "Lcom/example/M;", false)),
				List.of(new InjectEntry("x", "Lc;", "b", "(Ld;)V", false, true,
						"Lcom/example/M$LoomBridge;", "inject$0", "(Lc;Ld;)Lytloom/p/x/api/CallbackInfo;",
						"Lytloom/p/x/api/CallbackInfo;")));
		StringWriter out = new StringWriter();
		LoomDataCodec.writeVersion(data, out);
		assertEquals(data, LoomDataCodec.readVersion(new StringReader(out.toString())));
	}

	@Test
	void unknownKindNamesLine() {
		IOException e = assertThrows(IOException.class, () -> LoomDataCodec.readVersion(
				new StringReader("version\t1.0.0\nfingerprint\tLa;->a()V\nbogus\tx\n")));
		assertTrue(e.getMessage().contains("line 3"), e.getMessage());
	}

	@Test
	void resourcePaths() {
		assertEquals("loom/p/catalog.txt", LoomDataCodec.catalogPath("p"));
		assertEquals("loom/p/1.0.0/version.txt", LoomDataCodec.versionPath("p", "1.0.0"));
		assertEquals("loom/p/1.0.0/extension.dex", LoomDataCodec.extensionDexPath("p", "1.0.0"));
	}
}
