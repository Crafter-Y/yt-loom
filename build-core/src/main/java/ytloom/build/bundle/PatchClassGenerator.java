package ytloom.build.bundle;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import ytloom.build.ext.ProjectPrefix;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.PatchEntry;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Writes {@code <pkg>/LoomPatches}: one {@code public static final} patch field per named patch, which is how the
 * patchers discover patches in a bundle. Each field comes from the relocated backend factory.
 */
public final class PatchClassGenerator {
	static final String RUNTIME_PACKAGE = "ytloom/runtime/";

	private PatchClassGenerator() {
	}

	public static String className(ProjectPrefix prefix) {
		return prefix.pkg() + "/LoomPatches";
	}

	/** The factory's name after relocating {@code ytloom/runtime/} to {@link ProjectPrefix#patchRuntime()}. */
	public static String relocatedFactory(ProjectPrefix prefix, BackendSpec backend) {
		return prefix.patchRuntime() + backend.factory().substring(RUNTIME_PACKAGE.length());
	}

	public static byte[] generate(ProjectPrefix prefix, Catalog catalog, BackendSpec backend) {
		String owner = className(prefix);
		String patchDesc = "L" + backend.patchType() + ";";
		Map<String, String> fields = new LinkedHashMap<>(); // field → patch id
		Set<String> used = new HashSet<>();
		for (PatchEntry patch : catalog.patches()) {
			if (patch.name() == null) continue;
			String base = fieldName(patch.name());
			String name = base;
			for (int n = 2; !used.add(name); n++) name = base + "_" + n;
			fields.put(name, patch.id());
		}

		ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		cw.visit(Opcodes.V11, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, owner, null, "java/lang/Object", null);
		fields.keySet().forEach(f -> cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, f, patchDesc, null, null).visitEnd());
		MethodVisitor init = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
		init.visitCode();
		String factory = relocatedFactory(prefix, backend);
		fields.forEach((field, id) -> {
			init.visitLdcInsn(prefix.id());
			init.visitLdcInsn(id);
			init.visitMethodInsn(Opcodes.INVOKESTATIC, factory, "patch", "(Ljava/lang/String;Ljava/lang/String;)" + patchDesc, false);
			init.visitFieldInsn(Opcodes.PUTSTATIC, owner, field, patchDesc);
		});
		init.visitInsn(Opcodes.RETURN);
		init.visitMaxs(0, 0);
		init.visitEnd();
		cw.visitEnd();
		return cw.toByteArray();
	}

	/** camelCase of the words of {@code name}, Java identifier characters only. */
	static String fieldName(String name) {
		StringBuilder out = new StringBuilder();
		boolean upper = false;
		for (char c : name.toCharArray()) {
			if (Character.isLetterOrDigit(c) && c < 128) {
				out.append(out.length() == 0 ? Character.toLowerCase(c) : upper ? Character.toUpperCase(c) : c);
				upper = false;
			} else {
				upper = out.length() > 0;
			}
		}
		if (out.length() == 0) return "patch";
		if (Character.isDigit(out.charAt(0))) out.insert(0, '_');
		return out.toString();
	}
}
