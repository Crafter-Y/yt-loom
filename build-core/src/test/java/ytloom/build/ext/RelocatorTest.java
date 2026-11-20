package ytloom.build.ext;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;

import java.util.HashSet;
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

	@Test
	void twoPrefixesNeverCollide() {
		Map<String, byte[]> lib = Map.of("com/google/gson/Gson", cls("com/google/gson/Gson"));
		Set<String> a = new HashSet<>(Relocator.relocate(lib, map("ytloom/p/a")).keySet());
		Set<String> b = Relocator.relocate(lib, map("ytloom/p/b")).keySet();
		a.retainAll(b);
		assertEquals(Set.of(), a);
	}
}
