package ytloom.build;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import ytloom.build.ext.ProjectPrefix;
import ytloom.build.res.Aapt2;
import ytloom.build.testing.Compiled;
import ytloom.build.testing.World;
import ytloom.runtime.data.AccessEntry;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.FieldEntry;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.data.LoomDataCodec;
import ytloom.runtime.data.PatchEntry;
import ytloom.runtime.data.ResourceIndex;
import ytloom.runtime.data.VersionData;
import ytloom.testing.FixtureWorld;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LoomDataBuilderTest {
	static final ProjectPrefix PREFIX = ProjectPrefix.of("com.example", "test");
	static final String API = "L" + PREFIX.pkg() + "/api/CallbackInfo;";
	static int counter;

	static final String MIXIN = "package com.example.test;\nimport ytloom.api.*;\nimport com.example.*;\n"
			+ "@Mixin(Player.class)\npublic class HideAdsMixin {\n\tpublic HideAdsMixin(Player p) {}\n"
			+ "\t@Inject(method = \"play\", at = @At(\"HEAD\"), cancellable = true) private void onPlay(Video v, CallbackInfo ci) { if (v.isAd()) ci.cancel(); }\n}\n";

	static final String TRANSFORM = "package com.example.test;\nimport ytloom.api.res.*;\n"
			+ "@ResourceTransform\npublic class Rename implements ResourceTransformer {\n"
			+ "\tpublic void apply(ResourceContext res) { res.strings(\"values\").set(\"app_name\", \"Loom\"); }\n}\n";

	private static Path defaultOut;

	static LoomBuildInput input(String mixinSource) {
		return input(Map.of("com.example.test.HideAdsMixin", mixinSource), List.of());
	}

	static LoomBuildInput input(Map<String, String> sources, List<Path> runtimeJars) {
		FixtureWorld w = World.get();
		List<Path> classpath = new ArrayList<>(runtimeJars);
		classpath.add(w.namedJar());
		Path classes = Compiled.toDir(Path.of("build/data-builder-test/classes-" + counter++), sources, classpath.toArray(Path[]::new));
		return new LoomBuildInput(PREFIX, "hide-ads", "Hides ads", w.versions(), FixtureWorld.COMPILE_VERSION, List.of(classes),
				runtimeJars, Compiled.apiClasses(), w.namedJar(), null, w.namedV2(), w.snapshots(), w.apks(), w.apkMd5(), null, "test_", null, null);
	}

	/** An input with resources and transforms; skips the test without an SDK that has aapt2. */
	static LoomBuildInput resInput(Map<String, String> sources, Path resDir) {
		FixtureWorld w = World.get();
		assumeTrue(w.androidJar() != null, "No Android SDK with platform 35 and build-tools found (ANDROID_HOME)");
		Path classes = Compiled.toDir(Path.of("build/data-builder-test/classes-" + counter++), sources, w.namedJar());
		return new LoomBuildInput(PREFIX, "hide-ads", "Hides ads", w.versions(), FixtureWorld.COMPILE_VERSION, List.of(classes),
				List.of(), Compiled.apiClasses(), w.namedJar(), null, w.namedV2(), w.snapshots(), w.apks(), w.apkMd5(), resDir, "test_",
				Aapt2.locate(w.androidJar()), Path.of("build/data-builder-test/res-cache"));
	}

	static Path build(LoomBuildInput input) throws Exception {
		Path out = Files.createTempDirectory(Files.createDirectories(Path.of("build/data-builder-test")), "out");
		LoomDataBuilder.build(input, out);
		return out;
	}

	/** The output for {@link #MIXIN} alone, built once for the tests that only read it. */
	static synchronized Path defaultBuild() throws Exception {
		if (defaultOut == null) defaultOut = build(input(MIXIN));
		return defaultOut;
	}

	static Catalog catalog(Path out) throws Exception {
		try (Reader r = Files.newBufferedReader(out.resolve(LoomDataCodec.catalogPath(PREFIX.id())))) {
			return LoomDataCodec.readCatalog(r);
		}
	}

	static VersionData version(Path out, String v) throws Exception {
		try (Reader r = Files.newBufferedReader(out.resolve(LoomDataCodec.versionPath(PREFIX.id(), v)))) {
			return LoomDataCodec.readVersion(r);
		}
	}

	static Set<String> dexClasses(Path out, String v) throws Exception {
		byte[] dex = Files.readAllBytes(out.resolve(LoomDataCodec.extensionDexPath(PREFIX.id(), v)));
		return new DexBackedDexFile(Opcodes.forApi(26), dex).getClasses().stream().map(ClassDef::getType).collect(Collectors.toSet());
	}

	static Set<String> dexMethods(Path out, String v, String type) throws Exception {
		byte[] dex = Files.readAllBytes(out.resolve(LoomDataCodec.extensionDexPath(PREFIX.id(), v)));
		return new DexBackedDexFile(Opcodes.forApi(26), dex).getClasses().stream().filter(c -> c.getType().equals(type))
				.flatMap(c -> StreamSupport.stream(c.getMethods().spliterator(), false))
				.map(m -> m.getName()).collect(Collectors.toSet());
	}

	static Path resDir(Map<String, String> files) throws Exception {
		Path res = Files.createTempDirectory(Files.createDirectories(Path.of("build/data-builder-test")), "res");
		for (Map.Entry<String, String> e : files.entrySet()) {
			Path file = res.resolve(e.getKey());
			Files.createDirectories(file.getParent());
			Files.writeString(file, e.getValue());
		}
		return res;
	}

	@Test
	void projectWithoutPatchClassIsOnePatchForAllVersions() throws Exception {
		Catalog catalog = catalog(defaultBuild());

		assertEquals(List.of("1.0.0", "1.1.0"), catalog.versions());
		assertEquals(List.of(new PatchEntry("hide-ads", "hide-ads", "Hides ads", List.of(), List.of("1.0.0", "1.1.0"), List.of())),
				catalog.patches());
	}

	@Test
	void injectsUseEachVersionsOfficialNames() throws Exception {
		Path out = defaultBuild();

		InjectEntry i100 = version(out, "1.0.0").injects().get(0);
		InjectEntry i110 = version(out, "1.1.0").injects().get(0);
		assertEquals(List.of("La;", "a", "(Lb;)V", "(La;Lb;)" + API), List.of(i100.owner(), i100.name(), i100.desc(), i100.bridgeDesc()));
		assertEquals(List.of("Lc;", "b", "(Ld;)V", "(Lc;Ld;)" + API), List.of(i110.owner(), i110.name(), i110.desc(), i110.bridgeDesc()));
		assertEquals("Lcom/example/test/HideAdsMixin$LoomBridge;", i110.bridgeOwner());
		assertEquals(API, i110.callbackType());
		assertTrue(i110.cancellable());
		assertEquals("hide-ads", i110.patchId());
	}

	@Test
	void mixinFieldIsAddedToEachVersionsTarget() throws Exception {
		Path out = defaultBuild();

		for (String[] expected : new String[][]{{"1.0.0", "La;"}, {"1.1.0", "Lc;"}}) {
			FieldEntry field = version(out, expected[0]).fields().get(0);
			assertEquals(expected[1], field.owner());
			assertEquals("Lcom/example/test/HideAdsMixin;", field.type());
			assertFalse(field.isStatic());
		}
	}

	@Test
	void extensionShipsMixinBridgeAndRelocatedApi() throws Exception {
		Path out = defaultBuild();

		for (String v : List.of("1.0.0", "1.1.0")) {
			Set<String> classes = dexClasses(out, v);
			assertTrue(classes.containsAll(Set.of("Lcom/example/test/HideAdsMixin$LoomBridge;", "Lcom/example/test/HideAdsMixin;", API)),
					classes.toString());
			assertFalse(classes.stream().anyMatch(c -> c.startsWith("Lytloom/api/")), "api must be relocated: " + classes);
			assertFalse(classes.stream().anyMatch(c -> c.endsWith("/api/Mixin;")), "annotations are not shipped: " + classes);
		}
	}

	@Test
	void eachVersionGetsItsOwnFingerprint() throws Exception {
		Path out = defaultBuild();

		List<String> f100 = version(out, "1.0.0").fingerprint();
		List<String> f110 = version(out, "1.1.0").fingerprint();
		assertFalse(f100.isEmpty());
		assertFalse(f110.isEmpty());
		assertNotEquals(f100, f110);
	}

	@Test
	void runtimeDependenciesShipRelocated() throws Exception {
		Path lib = Compiled.toDir(Path.of("build/data-builder-test/lib-" + counter++),
				Map.of("lib.Util", "package lib;\npublic class Util {\n\tpublic static boolean skip() { return true; }\n}\n"));
		String mixin = MIXIN.replace("if (v.isAd())", "if (lib.Util.skip())");

		Path out = build(input(Map.of("com.example.test.HideAdsMixin", mixin), List.of(lib)));

		Set<String> classes = dexClasses(out, "1.0.0");
		assertTrue(classes.contains("L" + PREFIX.pkg() + "/lib/lib/Util;"), classes.toString());
		assertFalse(classes.contains("Llib/Util;"), classes.toString());
	}

	@Test
	void plainProjectHasNoWarnings() throws Exception {
		assertEquals(List.of(), LoomDataBuilder.build(input(MIXIN),
				Files.createTempDirectory(Files.createDirectories(Path.of("build/data-builder-test")), "out")));
	}

	@Test
	void unsupportedLibraryContentWarnsButBuilds() throws Exception {
		Path lib = Compiled.toDir(Path.of("build/data-builder-test/lib-" + counter++),
				Map.of("lib.Util", "package lib;\npublic class Util {\n\tpublic static boolean skip() { return true; }\n}\n"));
		Files.writeString(lib.resolve("lib/data.txt"), "x");
		String mixin = MIXIN.replace("if (v.isAd())", "if (lib.Util.skip())");
		Path out = Files.createTempDirectory(Files.createDirectories(Path.of("build/data-builder-test")), "out");

		List<String> warnings = LoomDataBuilder.build(input(Map.of("com.example.test.HideAdsMixin", mixin), List.of(lib)), out);

		assertTrue(warnings.stream().anyMatch(w -> w.contains("lib/data.txt")), warnings.toString());
		assertTrue(dexClasses(out, "1.0.0").contains("L" + PREFIX.pkg() + "/lib/lib/Util;"));
	}

	@Test
	void unusedLibraryClassesAreShrunkButProjectClassesStay() throws Exception {
		Path lib = Compiled.toDir(Path.of("build/data-builder-test/lib-" + counter++), Map.of(
				"lib.Util", "package lib;\npublic class Util {\n\tpublic static boolean skip() { return true; }\n"
						+ "\tpublic static void unusedMethod() {}\n}\n",
				"lib.Unused", "package lib;\npublic class Unused {}\n"));
		String mixin = MIXIN.replace("if (v.isAd())", "if (lib.Util.skip())");
		String helper = "package com.example.test;\npublic class Helper {\n\tpublic static void unused() {}\n}\n";

		Path out = build(input(Map.of("com.example.test.HideAdsMixin", mixin, "com.example.test.Helper", helper), List.of(lib)));

		Set<String> classes = dexClasses(out, "1.0.0");
		assertTrue(classes.contains("L" + PREFIX.pkg() + "/lib/lib/Util;"), classes.toString());
		assertFalse(classes.contains("L" + PREFIX.pkg() + "/lib/lib/Unused;"), classes.toString());
		assertTrue(classes.contains("Lcom/example/test/Helper;"), "project classes are never shrunk: " + classes);
		assertTrue(dexMethods(out, "1.0.0", "Lcom/example/test/Helper;").contains("unused"));
		assertFalse(dexMethods(out, "1.0.0", "L" + PREFIX.pkg() + "/lib/lib/Util;").contains("unusedMethod"));
	}

	@Test
	void libraryKeepRulesAreRelocatedAndApplied() throws Exception {
		Path lib = Compiled.toDir(Path.of("build/data-builder-test/lib-" + counter++), Map.of(
				"lib.Util", "package lib;\npublic class Util {\n\tpublic static boolean skip() { return true; }\n}\n",
				"lib.impl.Reflective", "package lib.impl;\npublic class Reflective {}\n"));
		Files.createDirectories(lib.resolve("META-INF/proguard"));
		Files.writeString(lib.resolve("META-INF/proguard/lib.pro"), "-keep class lib.impl.** { *; }\n");
		String mixin = MIXIN.replace("if (v.isAd())", "if (lib.Util.skip())");

		Path out = build(input(Map.of("com.example.test.HideAdsMixin", mixin), List.of(lib)));

		assertTrue(dexClasses(out, "1.0.0").contains("L" + PREFIX.pkg() + "/lib/lib/impl/Reflective;"));
	}

	@Test
	void problemsGroupedPerVersion() {
		String mixin = "package com.example.test;\nimport ytloom.api.*;\nimport com.example.*;\n"
				+ "@Mixin(targets = \"class_9\")\npublic class HideAdsMixin {\n\tpublic HideAdsMixin() {}\n"
				+ "\t@Inject(method = \"method_11\", at = @At(\"HEAD\")) void onRun(CallbackInfo ci) {}\n"
				+ "\tvoid old(Player p) { p.legacy(); }\n}\n";
		LoomBuildException e = assertThrows(LoomBuildException.class, () -> build(input(mixin)));
		String message = e.getMessage();
		assertTrue(message.contains("In 1.0.0:") && message.contains("In 1.1.0:"), message);
		assertTrue(message.indexOf("class_9") < message.indexOf("In 1.1.0:"), message);
		assertTrue(message.indexOf("legacy") > message.indexOf("In 1.1.0:"), message);
	}

	@Test
	void privateCallsUseAccessorsNotWidening() throws Exception {
		Path out = build(input(MIXIN.replace("\n}\n", "\n\tint peek(Player p) { return p.secret(); }\n}\n")));
		assertEquals(List.of(new AccessEntry(AccessEntry.Kind.CALL, "La;", "b", "()I", false)), version(out, "1.0.0").access());
		assertEquals(List.of(new AccessEntry(AccessEntry.Kind.CALL, "Lc;", "c", "()I", false)), version(out, "1.1.0").access());
	}

	@Test
	void patchVersionsFollowInjects() throws Exception {
		Path out = build(input(MIXIN.replace("@Mixin(Player.class)", "@Mixin(value = Player.class, versions = \"1.1.0\")")));
		assertEquals(List.of("1.1.0"), catalog(out).patches().get(0).versions());
		assertEquals(List.of(), version(out, "1.0.0").injects());
		assertEquals(1, version(out, "1.1.0").injects().size());
	}

	@Test
	void builderPackagesResources() throws Exception {
		Path res = resDir(Map.of(
				"drawable/test_icon.xml", "<vector/>",
				"values/strings.xml", "<resources><string name=\"test_hello\">Hello</string></resources>",
				"values-de/strings.xml", "<resources><string name=\"test_hello\">Hallo</string></resources>"));

		Path out = build(resInput(Map.of("com.example.test.HideAdsMixin", MIXIN), res));

		assertTrue(catalog(out).hasResources());
		ResourceIndex index;
		try (Reader r = Files.newBufferedReader(out.resolve(LoomDataCodec.resourceIndexPath(PREFIX.id())))) {
			index = LoomDataCodec.readResourceIndex(r);
		}
		assertEquals(List.of("res/drawable/test_icon.xml"), index.files());
		assertEquals(List.of("res/values/strings.xml", "res/values-de/strings.xml"), index.values());
		Path root = out.resolve(LoomDataCodec.resRoot(PREFIX.id()));
		assertEquals("<vector/>", Files.readString(root.resolve("res/drawable/test_icon.xml")));
		assertTrue(Files.readString(root.resolve("res/values-de/strings.xml")).contains("Hallo"));
	}

	@Test
	void noResNoFlag() throws Exception {
		Path out = defaultBuild();

		assertFalse(catalog(out).hasResources());
		assertFalse(Files.exists(out.resolve(LoomDataCodec.resourceIndexPath(PREFIX.id()))));
	}

	@Test
	void transformsReadOptionsFromFieldOnlyCopies() throws Exception {
		String options = "package com.example.test;\npublic class Opts {\n"
				+ "\t@ytloom.api.Option public static String title = \"Loom\";\n"
				+ "\tpublic static void use(com.example.Player p) {}\n}\n";
		String transform = "package com.example.test;\nimport ytloom.api.res.*;\n"
				+ "@ResourceTransform\npublic class Rename implements ResourceTransformer {\n"
				+ "\tpublic void apply(ResourceContext res) { res.strings(\"values\").set(\"app_name\", Opts.title); }\n}\n";
		Path out = build(resInput(Map.of("com.example.test.HideAdsMixin", MIXIN, "com.example.test.Opts", options,
				"com.example.test.Rename", transform), null));

		String copy = PREFIX.pkg() + "/t/com/example/test/Opts";
		assertEquals(copy, catalog(out).patches().get(0).options().get(0).transformOwner());
		List<String> members = new ArrayList<>();
		new ClassReader(Files.readAllBytes(out.resolve("transforms/" + copy + ".class"))).accept(new ClassVisitor(org.objectweb.asm.Opcodes.ASM9) {
			@Override
			public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
				members.add(name);
				return null;
			}

			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
				members.add(name + descriptor);
				return null;
			}
		}, 0);
		assertEquals(List.of("title"), members);
		List<String> read = new ArrayList<>();
		String rename = PREFIX.pkg() + "/t/com/example/test/Rename";
		new ClassReader(Files.readAllBytes(out.resolve("transforms/" + rename + ".class"))).accept(new ClassVisitor(org.objectweb.asm.Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
				return new MethodVisitor(org.objectweb.asm.Opcodes.ASM9) {
					@Override
					public void visitFieldInsn(int opcode, String owner, String field, String desc) {
						read.add(owner + "." + field);
					}
				};
			}
		}, 0);
		assertEquals(List.of(copy + ".title"), read);
		assertTrue(dexClasses(out, "1.0.0").contains("Lcom/example/test/Opts;"));
	}

	@Test
	void transformNotInExtension() throws Exception {
		Path out = build(resInput(Map.of("com.example.test.HideAdsMixin", MIXIN, "com.example.test.Rename", TRANSFORM), null));

		// Relocated under the project package, so two bundles with the same transform class never clash.
		String relocated = PREFIX.pkg() + "/t/com/example/test/Rename";
		assertEquals(List.of(relocated), catalog(out).patches().get(0).transforms());
		assertEquals(relocated, new ClassReader(Files.readAllBytes(out.resolve("transforms/" + relocated + ".class"))).getClassName());
		for (String v : List.of("1.0.0", "1.1.0")) {
			Set<String> classes = dexClasses(out, v);
			assertTrue(classes.contains("Lcom/example/test/HideAdsMixin;"), classes.toString());
			assertFalse(classes.contains("Lcom/example/test/Rename;"), classes.toString());
			assertFalse(classes.stream().anyMatch(c -> c.contains("/api/res/")), classes.toString());
		}
	}

	@Test
	void clashFailsBuild() throws Exception {
		Path res = resDir(Map.of("values/strings.xml", "<resources><string name=\"app_name\">Mine</string></resources>"));

		LoomBuildException e = assertThrows(LoomBuildException.class,
				() -> build(resInput(Map.of("com.example.test.HideAdsMixin", MIXIN), res)));

		assertTrue(e.getMessage().contains("In 1.0.0: resource string/app_name"), e.getMessage());
		assertTrue(e.getMessage().contains("In 1.1.0: resource string/app_name"), e.getMessage());
	}

	@Test
	void resourceAapt2RejectsFailsBuild() throws Exception {
		Path res = resDir(Map.of("values/strings.xml", "<resources><string name=\"test_bad\">Don't</string></resources>"));

		LoomBuildException e = assertThrows(LoomBuildException.class,
				() -> build(resInput(Map.of("com.example.test.HideAdsMixin", MIXIN), res)));

		assertTrue(e.getMessage().contains("strings.xml"), e.getMessage());
		assertTrue(e.getMessage().contains("aapt2"), e.getMessage());
	}

	@Test
	void unprefixedResourceWarns() throws Exception {
		Path res = resDir(Map.of("values/strings.xml", "<resources><string name=\"hello\">Hi</string></resources>"));
		Path out = Files.createTempDirectory(Files.createDirectories(Path.of("build/data-builder-test")), "out");

		List<String> warnings = LoomDataBuilder.build(resInput(Map.of("com.example.test.HideAdsMixin", MIXIN), res), out);

		assertEquals(List.of("string/hello does not start with test_"), warnings);
	}
}
