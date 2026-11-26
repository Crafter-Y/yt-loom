package ytloom.build.ext;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.LdcInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RelocatorTest {
	private static byte[] cls(String name, String... fieldTypes) {
		ClassWriter w = new ClassWriter(0);
		w.visit(Opcodes.V11, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
		for (int i = 0; i < fieldTypes.length; i++) w.visitField(Opcodes.ACC_PUBLIC, "f" + i, fieldTypes[i], null, null).visitEnd();
		w.visitEnd();
		return w.toByteArray();
	}

	private static Map<String, String> map(String pkg) {
		return Map.of("ytloom/api/", pkg + "/api/", "com/google/gson/", pkg + "/lib/com/google/gson/");
	}

	@Test
	void relocatesApiAndLibs() {
		Map<String, byte[]> out = Relocator.relocate(Map.of(
				"t/Uses", cls("t/Uses", "Lytloom/api/CallbackInfo;", "Lcom/google/gson/Gson;"),
				"com/google/gson/Gson", cls("com/google/gson/Gson")), map("ytloom/p/x"));
		assertEquals(Set.of("t/Uses", "ytloom/p/x/lib/com/google/gson/Gson"), out.keySet());
		ClassNode uses = new ClassNode();
		new ClassReader(out.get("t/Uses")).accept(uses, 0);
		assertEquals(List.of("Lytloom/p/x/api/CallbackInfo;", "Lytloom/p/x/lib/com/google/gson/Gson;"),
				uses.fields.stream().map((FieldNode f) -> f.desc).toList());
		ClassNode gson = new ClassNode();
		new ClassReader(out.get("ytloom/p/x/lib/com/google/gson/Gson")).accept(gson, 0);
		assertEquals("ytloom/p/x/lib/com/google/gson/Gson", gson.name);
	}

	private static byte[] strings(String name, String constant, String... loaded) {
		ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		w.visit(Opcodes.V11, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
		w.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, "C", "Ljava/lang/String;", null, constant).visitEnd();
		MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "names", "()V", null, null);
		m.visitCode();
		for (String s : loaded) {
			m.visitLdcInsn(s);
			m.visitInsn(Opcodes.POP);
		}
		m.visitInsn(Opcodes.RETURN);
		m.visitMaxs(0, 0);
		m.visitEnd();
		w.visitEnd();
		return w.toByteArray();
	}

	private static List<Object> constants(byte[] cls) {
		ClassNode node = new ClassNode();
		new ClassReader(cls).accept(node, 0);
		List<Object> out = new ArrayList<>();
		out.add(node.fields.getFirst().value);
		for (var insn : node.methods.getFirst().instructions) {
			if (insn instanceof LdcInsnNode ldc) out.add(ldc.cst);
		}
		return out;
	}

	@Test
	void stringsNamingRelocatedClassesMove() {
		Map<String, byte[]> out = Relocator.relocate(Map.of(
				"com/google/gson/Gson", strings("com/google/gson/Gson", "com.google.gson.internal.Impl",
						"com.google.gson.internal.Impl", "com/google/gson/internal/Impl", "com.google.gson.internal.Impl$Inner"),
				"com/google/gson/internal/Impl", cls("com/google/gson/internal/Impl"),
				"com/google/gson/internal/Impl$Inner", cls("com/google/gson/internal/Impl$Inner")), map("ytloom/p/x"));
		assertEquals(List.of("ytloom.p.x.lib.com.google.gson.internal.Impl", "ytloom.p.x.lib.com.google.gson.internal.Impl",
						"ytloom/p/x/lib/com/google/gson/internal/Impl", "ytloom.p.x.lib.com.google.gson.internal.Impl$Inner"),
				constants(out.get("ytloom/p/x/lib/com/google/gson/Gson")));
	}

	@Test
	void otherStringsStay() {
		Map<String, byte[]> out = Relocator.relocate(Map.of(
				"com/google/gson/Gson", strings("com/google/gson/Gson", "com.google.gson",
						"com.google.gson.Missing", "org.conscrypt.Conscrypt", "Gson", "com.google.gson.Gson is fast")), map("ytloom/p/x"));
		assertEquals(List.of("com.google.gson", "com.google.gson.Missing", "org.conscrypt.Conscrypt", "Gson", "com.google.gson.Gson is fast"),
				constants(out.get("ytloom/p/x/lib/com/google/gson/Gson")));
	}
}
