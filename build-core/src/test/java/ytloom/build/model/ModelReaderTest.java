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
		InjectDecl inject = mixin.injects().get(0);
		assertEquals("onPlay", inject.handlerName());
		assertEquals("(Lcom/example/Video;Lytloom/api/CallbackInfo;)V", inject.handlerDesc());
		assertTrue((inject.handlerAccess() & Opcodes.ACC_PRIVATE) != 0);
		assertEquals("play", inject.method());
		assertEquals("HEAD", inject.at());
		assertTrue(inject.cancellable());
		assertEquals(List.of("1.1.0"), inject.versions());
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
}
