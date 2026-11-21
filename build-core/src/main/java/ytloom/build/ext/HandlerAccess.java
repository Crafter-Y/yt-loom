package ytloom.build.ext;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import ytloom.build.ApiNames;

import java.util.Arrays;

/** Makes private {@code @Inject} handlers package-private in the shipped copy, so the bridge can call them. */
public final class HandlerAccess {
	private HandlerAccess() {
	}

	public static byte[] open(byte[] mixinClass) {
		ClassNode node = new ClassNode();
		new ClassReader(mixinClass).accept(node, 0);
		boolean changed = false;
		for (MethodNode method : node.methods) {
			if ((method.access & Opcodes.ACC_PRIVATE) == 0 || !hasInject(method)) continue;
			method.access &= ~Opcodes.ACC_PRIVATE;
			changed = true;
		}
		if (!changed) return mixinClass;
		ClassWriter writer = new ClassWriter(0);
		node.accept(writer);
		return writer.toByteArray();
	}

	private static boolean hasInject(MethodNode method) {
		for (var list : Arrays.asList(method.invisibleAnnotations, method.visibleAnnotations)) {
			if (list == null) continue;
			for (AnnotationNode a : list) {
				if (a.desc.equals(ApiNames.INJECT_DESC)) return true;
			}
		}
		return false;
	}
}
