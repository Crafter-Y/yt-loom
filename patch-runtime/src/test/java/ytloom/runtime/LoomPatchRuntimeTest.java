package ytloom.runtime;

import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import org.junit.jupiter.api.Test;
import ytloom.runtime.data.AccessEntry;
import ytloom.runtime.data.AccessorNames;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.FieldEntry;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.data.LoomDataCodec;
import ytloom.runtime.data.PatchEntry;
import ytloom.runtime.data.VersionData;
import ytloom.testing.FixtureWorld;

import java.io.Writer;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LoomPatchRuntimeTest {
	static final FixtureWorld WORLD = FixtureWorld.create(Path.of("build/fixture-world"));
	static final String BRIDGE_DESC = "(Lc;Ld;)Lytloom/p/p/api/CallbackInfo;";

	static InjectEntry inject(String name, String desc) {
		return new InjectEntry("hide", "Lc;", name, desc, false, true, "Lt/M$LoomBridge;", "inject$0", BRIDGE_DESC,
				"Lytloom/p/p/api/CallbackInfo;");
	}

	static final List<AccessEntry> ACCESS = List.of(new AccessEntry(AccessEntry.Kind.METHOD, "Lc;", "c", "()I", false),
			new AccessEntry(AccessEntry.Kind.CLASS, "Lc;", null, null, true));

	static final FieldEntry FIELD = new FieldEntry("hide", "Lc;", "$loom$p$t_M", "Lt/M;", false);

	static LoomPatchRuntime runtime(Map<String, List<String>> fingerprints, List<ClassDef> extension) throws Exception {
		return runtime(data(fingerprints, extension, ACCESS, FIELD));
	}

	/** A runtime for prefix "p" reading the given bundle data folders. */
	static LoomPatchRuntime runtime(Path... data) throws Exception {
		URL[] urls = new URL[data.length];
		for (int i = 0; i < data.length; i++) urls[i] = data[i].toUri().toURL();
		return new LoomPatchRuntime(new URLClassLoader(urls, null), "p");
	}

	/** Writes bundle data for prefix "p" into a fresh folder and returns it. */
	static Path data(Map<String, List<String>> fingerprints, List<ClassDef> extension, List<AccessEntry> access, FieldEntry field)
			throws Exception {
		Path dir = Files.createTempDirectory(Files.createDirectories(Path.of("build/runtime-test")), "data");
		Path catalog = dir.resolve(LoomDataCodec.catalogPath("p"));
		Files.createDirectories(catalog.getParent());
		try (Writer w = Files.newBufferedWriter(catalog)) {
			LoomDataCodec.writeCatalog(new Catalog("p", "p", List.of("1.0.0", "1.1.0"),
					List.of(new PatchEntry("hide", "Hide", "", List.of(), List.of("1.0.0", "1.1.0"), List.of())), false), w);
		}
		for (String v : List.of("1.0.0", "1.1.0")) {
			Path file = dir.resolve(LoomDataCodec.versionPath("p", v));
			Files.createDirectories(file.getParent());
			try (Writer w = Files.newBufferedWriter(file)) {
				LoomDataCodec.writeVersion(new VersionData(v, fingerprints.get(v), access, List.of(field),
						List.of(inject("b", "(Ld;)V"), inject("g", "()V"))), w);
			}
			DexPool pool = new DexPool(Opcodes.forApi(26));
			extension.forEach(pool::internClass);
			pool.writeTo(new FileDataStore(dir.resolve(LoomDataCodec.extensionDexPath("p", v)).toFile()));
		}
		return dir;
	}

	static final Map<String, List<String>> FINGERPRINTS = Map.of(
			"1.0.0", List.of("La;->g()V"),
			"1.1.0", List.of("Lf;->a()V"));

	static ClassDef emptyClass(String type) {
		return new ImmutableClassDef(type, AccessFlags.PUBLIC.getValue(), "Ljava/lang/Object;", null, null, null, null, null);
	}

	static FakeAdapter apk(String v) throws Exception {
		return new FakeAdapter(WORLD.apks().get(v));
	}

	@Test
	void detectsVersionByFingerprint() throws Exception {
		LoomPatchRuntime runtime = runtime(FINGERPRINTS, List.of());
		assertEquals("1.1.0", runtime.detect(apk("1.1.0"), null));
		assertEquals("1.0.0", runtime.detect(apk("1.0.0"), null));
	}

	@Test
	void acceptsHintMatchingFingerprint() throws Exception {
		assertEquals("1.1.0", runtime(FINGERPRINTS, List.of()).detect(apk("1.1.0"), "1.1.0"));
	}

	@Test
	void hintMismatchFails() throws Exception {
		LoomPatchException e = assertThrows(LoomPatchException.class, () -> runtime(FINGERPRINTS, List.of()).detect(apk("1.1.0"), "1.0.0"));
		assertTrue(e.getMessage().contains("1.0.0") && e.getMessage().contains("1.1.0"), e.getMessage());
	}

	@Test
	void hintNotInCatalogFails() throws Exception {
		LoomPatchException e = assertThrows(LoomPatchException.class, () -> runtime(FINGERPRINTS, List.of()).detect(apk("1.1.0"), "2.0.0"));
		assertTrue(e.getMessage().contains("2.0.0") && e.getMessage().contains("1.0.0, 1.1.0"), e.getMessage());
	}

	@Test
	void noMatchListsVersions() throws Exception {
		LoomPatchException e = assertThrows(LoomPatchException.class, () -> runtime(FINGERPRINTS, List.of()).detect(new FakeAdapter(), null));
		assertTrue(e.getMessage().contains("1.0.0, 1.1.0"), e.getMessage());
	}

	@Test
	void ambiguousFails() throws Exception {
		Map<String, List<String>> same = Map.of("1.0.0", List.of("Lcom/example/KeptName;->keep()V"),
				"1.1.0", List.of("Lcom/example/KeptName;->keep()V"));
		LoomPatchException e = assertThrows(LoomPatchException.class, () -> runtime(same, List.of()).detect(apk("1.1.0"), null));
		assertTrue(e.getMessage().contains("1.0.0") && e.getMessage().contains("1.1.0"), e.getMessage());
	}

	@Test
	void applyPatchAddsInstanceHolderField() throws Exception {
		FakeAdapter adapter = apk("1.1.0");
		runtime(FINGERPRINTS, List.of()).applyPatch(adapter, "1.1.0", "hide");
		assertEquals(AccessFlags.PUBLIC.getValue() | AccessFlags.VOLATILE.getValue(),
				field(adapter.findClass("Lc;"), "$loom$p$t_M").getAccessFlags());
	}

	@Test
	void applyPatchAddsStaticHolderFieldForStaticTarget() throws Exception {
		FakeAdapter adapter = apk("1.1.0");
		FieldEntry field = new FieldEntry("hide", "Lc;", "$loom$p$t_S", "Lt/S;", true);
		runtime(data(FINGERPRINTS, List.of(), ACCESS, field)).applyPatch(adapter, "1.1.0", "hide");
		assertTrue(AccessFlags.STATIC.isSet(field(adapter.findClass("Lc;"), "$loom$p$t_S").getAccessFlags()));
	}

	@Test
	void applyPatchLeavesOtherPatchesEntriesAlone() throws Exception {
		FakeAdapter adapter = apk("1.1.0");
		ClassDef before = adapter.findClass("Lc;");
		runtime(FINGERPRINTS, List.of()).applyPatch(adapter, "1.1.0", "other");
		assertSame(before, adapter.findClass("Lc;"));
	}

	@Test
	void applyPatchInjectsBridgeCallIntoEachTarget() throws Exception {
		FakeAdapter adapter = apk("1.1.0");
		runtime(FINGERPRINTS, List.of()).applyPatch(adapter, "1.1.0", "hide");
		for (String name : List.of("b", "g")) {
			Method m = method(adapter.findClass("Lc;"), name);
			Instruction first = m.getImplementation().getInstructions().iterator().next();
			assertEquals(Opcode.INVOKE_STATIC_RANGE, first.getOpcode(), name);
			assertEquals("inject$0", ((MethodReference) ((ReferenceInstruction) first).getReference()).getName());
		}
	}

	@Test
	void applyPatchNamesMissingMethod() throws Exception {
		FakeAdapter adapter = apk("1.0.0"); // the data for 1.0.0 names 1.1.0's members
		LoomPatchException e = assertThrows(LoomPatchException.class,
				() -> runtime(FINGERPRINTS, List.of()).applyPatch(adapter, "1.0.0", "hide"));
		assertTrue(e.getMessage().contains("1.0.0") && e.getMessage().contains("Lc;"), e.getMessage());
	}

	static Method method(ClassDef cls, String name) {
		for (Method m : cls.getMethods()) if (m.getName().equals(name)) return m;
		throw new AssertionError(name);
	}

	static Field field(ClassDef cls, String name) {
		for (Field f : cls.getFields()) if (f.getName().equals(name)) return f;
		throw new AssertionError(name);
	}

	@Test
	void applyCoreMakesListedMembersPublicAndClassNonFinal() throws Exception {
		FakeAdapter adapter = apk("1.1.0");
		adapter.setClassAccess("Lc;", AccessFlags.FINAL.getValue());
		assertTrue(AccessFlags.PRIVATE.isSet(method(adapter.findClass("Lc;"), "c").getAccessFlags()));
		runtime(FINGERPRINTS, List.of()).applyCore(adapter, "1.1.0");
		assertEquals(AccessFlags.PUBLIC.getValue(), method(adapter.findClass("Lc;"), "c").getAccessFlags());
		assertEquals(AccessFlags.PUBLIC.getValue(), adapter.findClass("Lc;").getAccessFlags(), "public, final cleared");
	}

	@Test
	void extensionClassAlreadyInApkFails() throws Exception {
		LoomPatchRuntime runtime = runtime(FINGERPRINTS, List.of(emptyClass("Lytloom/p/p/api/CallbackInfo;"), emptyClass("Lc;")));
		LoomPatchException e = assertThrows(LoomPatchException.class, () -> runtime.checkNoConflicts(apk("1.1.0"), "1.1.0"));
		assertTrue(e.getMessage().contains("Lc;"), e.getMessage());
		runtime(FINGERPRINTS, List.of(emptyClass("Lytloom/p/p/api/CallbackInfo;"))).checkNoConflicts(apk("1.1.0"), "1.1.0");
	}

	@Test
	void detectedVersionIsRememberedPerPatchingRun() {
		Object one = new Object();
		Object two = new Object();
		LoomPatchRuntime.remember(one, "1.0.0");
		LoomPatchRuntime.remember(two, "1.1.0");
		assertEquals("1.0.0", LoomPatchRuntime.detected(one));
		assertEquals("1.1.0", LoomPatchRuntime.detected(two));
		assertEquals("1.1.0", LoomPatchRuntime.lastDetected());
		assertThrows(LoomPatchException.class, () -> LoomPatchRuntime.detected(new Object()));
	}

	@Test
	void callEntryAddsAccessorAndKeepsTargetPrivate() throws Exception {
		List<AccessEntry> access = List.of(new AccessEntry(AccessEntry.Kind.CALL, "Lc;", "c", "()I", false));
		FakeAdapter adapter = apk("1.1.0");
		runtime(data(FINGERPRINTS, List.of(), access, FIELD)).applyCore(adapter, "1.1.0");
		assertTrue(AccessFlags.PRIVATE.isSet(method(adapter.findClass("Lc;"), "c").getAccessFlags()), "target stays private");
		Method accessor = method(adapter.findClass("Lc;"), AccessorNames.of("p", "c", "()I"));
		assertEquals(List.of("Lc;"), accessor.getParameterTypes().stream().map(CharSequence::toString).toList());
	}

	@Test
	void sameBundleIdTwiceFails() throws Exception {
		LoomPatchRuntime runtime = runtime(data(FINGERPRINTS, List.of(), ACCESS, FIELD),
				data(FINGERPRINTS, List.of(), ACCESS, FIELD));
		LoomPatchException e = assertThrows(LoomPatchException.class, runtime::catalog);
		assertTrue(e.getMessage().contains("\"p\"") && e.getMessage().contains("2"), e.getMessage());
	}
}
