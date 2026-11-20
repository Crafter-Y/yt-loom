package ytloom.build.ext;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import ytloom.build.mappings.VersionMappings;
import ytloom.build.resolve.CtorKind;
import ytloom.build.resolve.ResolvedInject;
import ytloom.build.testing.Compiled;
import ytloom.build.testing.World;
import ytloom.testing.FixtureWorld;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ExtensionRemapperTest {
	static VersionMappings mappings(String v) {
		FixtureWorld w = World.get();
		return VersionMappings.load(v, w.namedV2(), w.snapshots().get(v));
	}

	static List<AbstractInsnNode> insns(byte[] cls) {
		ClassNode node = new ClassNode();
		new ClassReader(cls).accept(node, 0);
		List<AbstractInsnNode> all = new ArrayList<>();
		for (MethodNode m : node.methods) m.instructions.forEach(all::add);
		return all;
	}

	@Test
	void remapsToVersion() {
		Map<String, byte[]> named = Compiled.classes(Map.of("t.Calls",
				"package t;\nimport com.example.*;\npublic class Calls {\n\tvoid run(Player p, Video v) { p.play(v); }\n}\n"),
				World.get().namedJar());
		Map<String, byte[]> official = ExtensionRemapper.remap(named, mappings("1.1.0"), World.get().namedJar(), null);
		MethodInsnNode call = insns(official.get("t/Calls")).stream()
				.filter(i -> i instanceof MethodInsnNode m && !m.name.equals("<init>")).map(i -> (MethodInsnNode) i)
				.findFirst().orElseThrow();
		assertEquals(List.of("c", "b", "(Ld;)V"), List.of(call.owner, call.name, call.desc));
	}

	@Test
	void remapsBridgeFieldOwnerOnly() {
		ProjectPrefix prefix = ProjectPrefix.of("g", "n");
		ResolvedInject inject = new ResolvedInject("t/M", "onNop", "(Lytloom/api/CallbackInfo;)V", "com/example/Player",
				"nop", "()V", "c", "g", "()V", false, false, CtorKind.NO_ARG);
		byte[] bridge = BridgeGenerator.generate("t/M", List.of(inject), prefix, new ArrayList<>());
		Map<String, byte[]> official = ExtensionRemapper.remap(Map.of("t/M$LoomBridge", bridge), mappings("1.1.0"),
				World.get().namedJar(), null);
		FieldInsnNode get = insns(official.get("t/M$LoomBridge")).stream()
				.filter(i -> i instanceof FieldInsnNode).map(i -> (FieldInsnNode) i).findFirst().orElseThrow();
		assertEquals("c", get.owner);
		assertEquals(FieldNames.mixinField(prefix, "t/M"), get.name);
	}
}
