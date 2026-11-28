package ytloom.build.ext;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import ytloom.build.mappings.VersionMappings;
import ytloom.build.model.InjectorKind;
import ytloom.build.resolve.CtorKind;
import ytloom.build.resolve.ResolvedInject;
import ytloom.runtime.sites.AtEntry;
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
	void remapsMembersInheritedFromYoutubeClass() {
		Map<String, byte[]> named = Compiled.classes(Map.of("t.Sub",
				"package t;\nimport com.example.*;\npublic class Sub extends Player {\n"
						+ "\t@Override public int volume() { return 1; }\n\tint twice() { return volume() * 2; }\n}\n"),
				World.get().namedJar());
		Map<String, byte[]> official = ExtensionRemapper.remap(named, mappings("1.1.0"), World.get().namedJar(), null);
		ClassNode sub = new ClassNode();
		new ClassReader(official.get("t/Sub")).accept(sub, 0);

		assertEquals("c", sub.superName);
		assertTrue(sub.methods.stream().anyMatch(m -> m.name.equals("e") && m.desc.equals("()I")), "the override takes 1.1.0's name");
		MethodInsnNode call = insns(official.get("t/Sub")).stream()
				.filter(i -> i instanceof MethodInsnNode m && m.owner.equals("t/Sub")).map(i -> (MethodInsnNode) i)
				.findFirst().orElseThrow();
		assertEquals("e", call.name);
	}

	@Test
	void remapsLambdaInterfaceMethod() {
		Map<String, byte[]> named = Compiled.classes(Map.of("t.Lambdas",
				"package t;\nimport com.example.*;\npublic class Lambdas {\n\tListener make() { return v -> {}; }\n}\n"),
				World.get().namedJar());
		for (String[] expected : new String[][]{{"1.0.0", "a", "()Lg;"}, {"1.1.0", "b", "()Lh;"}}) {
			Map<String, byte[]> official = ExtensionRemapper.remap(named, mappings(expected[0]), World.get().namedJar(), null);
			InvokeDynamicInsnNode indy = insns(official.get("t/Lambdas")).stream()
					.filter(i -> i instanceof InvokeDynamicInsnNode).map(i -> (InvokeDynamicInsnNode) i).findFirst().orElseThrow();
			assertEquals(expected[1], indy.name, "the lambda implements the interface method under its " + expected[0] + " name");
			assertEquals(expected[2], indy.desc);
		}
	}

	@Test
	void remapsBridgeFieldOwnerOnly() {
		ProjectPrefix prefix = ProjectPrefix.of("g", "n");
		ResolvedInject inject = new ResolvedInject("t/M", "onNop", "(Lytloom/api/CallbackInfo;)V", "com/example/Player",
				"nop", "()V", "c", "g", "()V", false, false, CtorKind.NO_ARG, InjectorKind.INJECT,
				new AtEntry(AtEntry.Point.HEAD, null, 0, null, -1, AtEntry.Shift.BEFORE, null, null), false, 1, null, -1, List.of());
		byte[] bridge = BridgeGenerator.generate("t/M", List.of(inject), prefix).classFile();
		Map<String, byte[]> official = ExtensionRemapper.remap(Map.of("t/M$LoomBridge", bridge), mappings("1.1.0"),
				World.get().namedJar(), null);
		FieldInsnNode get = insns(official.get("t/M$LoomBridge")).stream()
				.filter(i -> i instanceof FieldInsnNode).map(i -> (FieldInsnNode) i).findFirst().orElseThrow();
		assertEquals("c", get.owner);
		assertEquals(FieldNames.mixinField(prefix, "t/M", false), get.name);
	}
}
