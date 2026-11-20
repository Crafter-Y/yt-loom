package ytloom.build.ext;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import ytloom.build.apk.ApkIndex;
import ytloom.build.testing.Compiled;
import ytloom.build.testing.World;
import ytloom.runtime.data.AccessEntry;
import ytloom.runtime.data.AccessorNames;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AccessorRewriterTest {
	static AccessorRewriter.Result rewrite(String body) {
		Map<String, byte[]> named = Compiled.classes(Map.of("t.Uses",
				"package t;\nimport com.example.*;\nimport java.util.function.*;\npublic class Uses {\n" + body + "\n}\n"),
				World.get().namedJar());
		Map<String, byte[]> official = ExtensionRemapper.remap(named, ExtensionRemapperTest.mappings("1.0.0"), World.get().namedJar(), null);
		return AccessorRewriter.rewrite(official, ApkIndex.read(World.get().apks().get("1.0.0")), "x");
	}

	static List<AbstractInsnNode> insns(byte[] cls) {
		ClassNode node = new ClassNode();
		new ClassReader(cls).accept(node, 0);
		List<AbstractInsnNode> all = new ArrayList<>();
		for (MethodNode m : node.methods) m.instructions.forEach(all::add);
		return all;
	}

	static final String SECRET = AccessorNames.of("x", "b", "()I");

	@Test
	void privateCallGoesThroughAccessor() {
		AccessorRewriter.Result result = rewrite("int run(Player p) { return p.secret() + p.volume(); }");
		List<MethodInsnNode> calls = insns(result.classes().get("t/Uses")).stream()
				.filter(i -> i instanceof MethodInsnNode m && !m.name.equals("<init>")).map(i -> (MethodInsnNode) i).toList();
		MethodInsnNode secret = calls.get(0);
		assertEquals(List.of(Opcodes.INVOKESTATIC, "a", SECRET, "(La;)I"), List.of(secret.getOpcode(), secret.owner, secret.name, secret.desc));
		MethodInsnNode volume = calls.get(1);
		assertEquals(List.of(Opcodes.INVOKEVIRTUAL, "a", "d"), List.of(volume.getOpcode(), volume.owner, volume.name), "public calls stay");
		assertEquals(List.of(new AccessEntry(AccessEntry.Kind.CALL, "La;", "b", "()I", false)), result.calls());
	}

	@Test
	void methodReferenceGoesThroughAccessor() {
		AccessorRewriter.Result result = rewrite("IntSupplier run(Player p) { return p::secret; }");
		InvokeDynamicInsnNode indy = insns(result.classes().get("t/Uses")).stream()
				.filter(i -> i instanceof InvokeDynamicInsnNode).map(i -> (InvokeDynamicInsnNode) i).findFirst().orElseThrow();
		Handle impl = (Handle) indy.bsmArgs[1];
		assertEquals(List.of(Opcodes.H_INVOKESTATIC, "a", SECRET, "(La;)I"), List.of(impl.getTag(), impl.getOwner(), impl.getName(), impl.getDesc()));
		assertEquals(1, result.calls().size());
	}

	@Test
	void publicOnlyCodeIsUntouched() {
		AccessorRewriter.Result result = rewrite("int run(Player p) { return p.volume(); }");
		assertEquals(List.of(), result.calls());
	}
}
