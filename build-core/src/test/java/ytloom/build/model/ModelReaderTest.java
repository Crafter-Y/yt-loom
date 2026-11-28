package ytloom.build.model;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import ytloom.build.testing.Compiled;
import ytloom.build.testing.World;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ModelReaderTest {
	@Test
	void readsMixinAndInject() {
		Path dir = Compiled.toDir(Path.of("build/model-test/reads"), Map.of(
				"m.HideAds", "package m;\n"
						+ "import ytloom.api.*;\n"
						+ "import com.example.*;\n"
						+ "@Mixin(value = Player.class, targets = \"class_9\", versions = {\"1.0.0\"})\n"
						+ "public class HideAds {\n"
						+ "\tpublic HideAds(Player p) {}\n"
						+ "\tpublic HideAds() {}\n"
						+ "\t@Inject(method = \"play\", at = @At(\"HEAD\"), cancellable = true, versions = \"1.1.0\")\n"
						+ "\tprivate void onPlay(Video v, CallbackInfo ci) {}\n"
						+ "}\n"),
				World.get().namedJar());

		ProjectModel model = ModelReader.read(List.of(dir));
		MixinDecl mixin = model.mixins().get(0);
		assertEquals("m/HideAds", mixin.className());
		assertEquals(List.of("com/example/Player"), mixin.targetClasses());
		assertEquals(List.of("class_9"), mixin.targetStrings());
		assertEquals(List.of("1.0.0"), mixin.versions());
		assertEquals(Set.of("(Lcom/example/Player;)V", "()V"), mixin.publicCtorDescs());
		InjectorDecl inject = mixin.injects().get(0);
		assertEquals("onPlay", inject.handlerName());
		assertEquals("(Lcom/example/Video;Lytloom/api/CallbackInfo;)V", inject.handlerDesc());
		assertTrue((inject.handlerAccess() & Opcodes.ACC_PRIVATE) != 0);
		assertEquals("play", inject.method());
		assertEquals(InjectorKind.INJECT, inject.kind());
		assertEquals("HEAD", inject.at().point());
		assertTrue(inject.cancellable());
		assertEquals(List.of("1.1.0"), inject.versions());
	}

	@Test
	void readsAtAttributesAndSlice() {
		Path dir = Compiled.toDir(Path.of("build/model-test/at"), Map.of(
				"m.M", "package m;\n"
						+ "import ytloom.api.*;\n"
						+ "import com.example.*;\n"
						+ "@Mixin(Player.class)\n"
						+ "public class M {\n"
						+ "\t@Inject(method = \"play\", at = @At(value = \"FIELD\", target = \"Lcom/example/Player;lastPlayed:Lcom/example/Video;\",\n"
						+ "\t\topcode = At.GETSTATIC, constant = \"5\", ordinal = 2, shift = At.Shift.AFTER),\n"
						+ "\t\tslice = @Slice(from = @At(value = \"INVOKE\", target = \"Lcom/example/Video;isAd()Z\")))\n"
						+ "\tstatic void onPlay(Video v, CallbackInfo ci) {}\n"
						+ "}\n"),
				World.get().namedJar());

		InjectorDecl inject = ModelReader.read(List.of(dir)).mixins().get(0).injects().get(0);
		assertEquals(new AtDecl("FIELD", "Lcom/example/Player;lastPlayed:Lcom/example/Video;", 178, "5", 2, "AFTER"), inject.at());
		assertEquals(new AtDecl("INVOKE", "Lcom/example/Video;isAd()Z", 0, null, -1, "BEFORE"), inject.sliceFrom());
		assertEquals(new AtDecl("TAIL", null, 0, null, -1, "BEFORE"), inject.sliceTo());
		assertTrue((inject.handlerAccess() & Opcodes.ACC_STATIC) != 0);
	}

	@Test
	void readsPatch() {
		Path dir = Compiled.toDir(Path.of("build/model-test/patch"), Map.of(
				"m.Helper", "package m;\npublic class Helper {}\n",
				"m.P", "package m;\n@ytloom.api.Patch(name = \"Hide\", description = \"d\", include = Helper.class, dependsOn = P.class)\nclass P {}\n"));

		ProjectModel model = ModelReader.read(List.of(dir));

		assertEquals(List.of(new PatchDecl("m/P", "Hide", "d", List.of("m/Helper"), List.of("m/P"))), model.patches());
	}

	@Test
	void readsTransform() {
		Path dir = Compiled.toDir(Path.of("build/model-test/transform"), Map.of(
				"t.Rename", "package t;\n"
						+ "import ytloom.api.res.*;\n"
						+ "@ResourceTransform\n"
						+ "public class Rename implements ResourceTransformer {\n"
						+ "\tpublic void apply(ResourceContext res) {}\n"
						+ "}\n",
				"t.Broken", "package t;\n@ytloom.api.res.ResourceTransform\npublic class Broken {\n\tBroken(int x) {}\n}\n"));

		ProjectModel model = ModelReader.read(List.of(dir));

		assertEquals(List.of(new TransformDecl("t/Broken"), new TransformDecl("t/Rename")), model.transforms());
	}

	@Test
	void readsOptionsWithTheirDefaults() {
		Path dir = Compiled.toDir(Path.of("build/model-test/options"), Map.of(
				"o.Opts", "package o;\n"
						+ "import ytloom.api.Option;\n"
						+ "public class Opts {\n"
						+ "\t@Option(key = \"pkg\", title = \"Package\", description = \"d\", required = true)\n"
						+ "\tpublic static String name = \"app.\" + \"x\";\n"
						+ "\t@Option public static boolean on = true;\n"
						+ "\t@Option public static int count = 300;\n"
						+ "\t@Option public static long big = 1L << 40;\n"
						+ "\t@Option public static String unset;\n"
						+ "\tpublic static String plain = \"not an option\";\n"
						+ "}\n"));

		List<OptionDecl> options = ModelReader.read(List.of(dir)).options();

		int access = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
		assertEquals(List.of(
				new OptionDecl("o/Opts", "big", "J", access, "big", "", "", false, 1L << 40, true),
				new OptionDecl("o/Opts", "count", "I", access, "count", "", "", false, 300, true),
				new OptionDecl("o/Opts", "name", "Ljava/lang/String;", access, "pkg", "Package", "d", true, "app.x", true),
				new OptionDecl("o/Opts", "on", "Z", access, "on", "", "", false, true, true),
				new OptionDecl("o/Opts", "unset", "Ljava/lang/String;", access, "unset", "", "", false, null, true)), options);
	}

	@Test
	void marksOptionsWithoutConstantInitializer() {
		Path dir = Compiled.toDir(Path.of("build/model-test/option-init"), Map.of(
				"o.Opts", "package o;\n"
						+ "public class Opts {\n"
						+ "\t@ytloom.api.Option public static String computed = String.valueOf(42);\n"
						+ "\t@ytloom.api.Option public static int constant = 7;\n"
						+ "}\n"));

		List<OptionDecl> options = ModelReader.read(List.of(dir)).options();

		assertFalse(options.get(0).constantInit(), options.get(0).toString());
		assertTrue(options.get(1).constantInit());
		assertEquals(7, options.get(1).defaultValue());
	}
}
