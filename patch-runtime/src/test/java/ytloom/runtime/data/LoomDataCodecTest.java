package ytloom.runtime.data;

import org.junit.jupiter.api.Test;
import ytloom.runtime.sites.AtEntry;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LoomDataCodecTest {
	@Test
	void catalogRoundTrip() throws IOException {
		Catalog catalog = new Catalog("com_example_x", "Example X", List.of("1.0.0", "1.1.0"), List.of(
				new PatchEntry("x", "Hide ads", "Tab\there,\nnewline and back\\slash", List.of("shared-0"),
						List.of("1.0.0", "1.1.0"), List.of("t/Rename", "t/Other"), List.of(
						new OptionEntry("pkg", OptionEntry.STRING, "a/P", "pkg", "app.x", "Package", "d", true, "t/a/P"),
						new OptionEntry("none", OptionEntry.STRING, "a/P", "none", null, "", "", false, null),
						new OptionEntry("on", OptionEntry.BOOLEAN, "a/P", "on", true, "", "", false, null),
						new OptionEntry("n", OptionEntry.INT, "a/P", "n", -3, "", "", false, null),
						new OptionEntry("big", OptionEntry.LONG, "a/P", "big", 1L << 40, "", "", false, null))),
				new PatchEntry("shared-0", null, "", List.of(), List.of("1.1.0"), List.of())), true);
		StringWriter out = new StringWriter();
		LoomDataCodec.writeCatalog(catalog, out);
		Catalog read = LoomDataCodec.readCatalog(new StringReader(out.toString()));
		assertEquals(catalog, read);
		assertNull(read.patches().get(1).name(), "hidden patch");
	}

	@Test
	void resourceIndexRoundTrip() throws IOException {
		ResourceIndex index = new ResourceIndex(List.of("res/drawable/a.xml"),
				List.of("res/values/strings.xml", "res/values-de/strings.xml"));
		StringWriter out = new StringWriter();
		LoomDataCodec.writeResourceIndex(index, out);
		assertEquals(index, LoomDataCodec.readResourceIndex(new StringReader(out.toString())));
	}

	@Test
	void versionRoundTrip() throws IOException {
		VersionData data = new VersionData("1.1.0",
				List.of("Lc;->b(Ld;)V", "Lf;->a()V"),
				List.of(new AccessEntry(AccessEntry.Kind.CLASS, "Lc;", null, null, true),
						new AccessEntry(AccessEntry.Kind.METHOD, "Lc;", "c", "()I", false),
						new AccessEntry(AccessEntry.Kind.FIELD, "Lc;", "a", "Ld;", false),
						new AccessEntry(AccessEntry.Kind.CALL, "Lc;", "d", "(I)V", false)),
				List.of(new FieldEntry("x", "Lc;", "$loom$p$M", "Lcom/example/M;", true)),
				List.of(new InjectEntry("x", "Lc;", "b", "(Ld;)V", false, true,
						"Lcom/example/M$LoomBridge;", "inject$0", "(Lc;Ld;)Lytloom/p/x/api/CallbackInfo;",
						"Lytloom/p/x/api/CallbackInfo;")));
		StringWriter out = new StringWriter();
		LoomDataCodec.writeVersion(data, out);
		assertEquals(data, LoomDataCodec.readVersion(new StringReader(out.toString())));
	}

	@Test
	void injectEntryWithAtRoundTrips() throws IOException {
		AtEntry from = new AtEntry(AtEntry.Point.INVOKE, "Lc;->a()V", 0, null, -1, AtEntry.Shift.BEFORE, null, null);
		AtEntry at = new AtEntry(AtEntry.Point.FIELD, "Lc;->f:I", AtEntry.GETFIELD, "\"a\tb\"", 1, AtEntry.Shift.AFTER, from, null);
		VersionData data = new VersionData("1.1.0", List.of(), List.of(), List.of(),
				List.of(new InjectEntry("x", "Lc;", "b", "(Ld;)V", false, true, "Lcom/example/M$LoomBridge;", "inject$0",
						"(Lc;Ld;)V", "Lytloom/p/x/api/CallbackInfo;", "WRAP_OPERATION", at, 2, "flag", 3, List.of())));
		StringWriter out = new StringWriter();
		LoomDataCodec.writeVersion(data, out);
		assertEquals(data, LoomDataCodec.readVersion(new StringReader(out.toString())));
	}

	@Test
	void unknownRecordNamesItsLine() {
		IOException e = assertThrows(IOException.class, () -> LoomDataCodec.readVersion(
				new StringReader("version\t1.0.0\nfingerprint\tLa;->a()V\nbogus\tx\n")));
		assertTrue(e.getMessage().contains("line 3"), e.getMessage());
	}
}
