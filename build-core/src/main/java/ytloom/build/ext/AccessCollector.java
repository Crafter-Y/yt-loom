package ytloom.build.ext;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import ytloom.build.apk.ApkIndex;
import ytloom.build.apk.ClassInfo;
import ytloom.build.apk.MemberInfo;
import ytloom.build.apk.Resolution;
import ytloom.runtime.data.AccessEntry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Lists the APK classes and members our (official-name) classes use but ART would refuse: non-public ones, plus
 * superclasses we extend, methods we override and final fields we write, which must also be non-final.
 */
public final class AccessCollector {
	private AccessCollector() {
	}

	public static List<AccessEntry> collect(Map<String, byte[]> officialClasses, ApkIndex apk) {
		TreeSet<AccessEntry> entries = new TreeSet<>();
		for (byte[] bytes : officialClasses.values()) {
			ClassNode node = new ClassNode();
			new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

			ReferenceChecker.forEachClassRef(node, name -> apk.cls(name).ifPresent(cls -> {
				if (!isPublic(cls.access())) entries.add(classEntry(cls.name(), false));
			}));
			for (MethodNode method : node.methods) {
				for (AbstractInsnNode insn : method.instructions) {
					Resolution r = Resolution.MISSING;
					if (insn instanceof MethodInsnNode m && !m.owner.startsWith("[")) r = apk.resolveMethod(m.owner, m.name, m.desc);
					else if (insn instanceof FieldInsnNode f) r = apk.resolveField(f.owner, f.name, f.desc);
					if (r.kind() != Resolution.Kind.FOUND) continue;
					MemberInfo member = r.member();
					boolean finalWrite = insn instanceof FieldInsnNode f && (f.getOpcode() == Opcodes.PUTFIELD || f.getOpcode() == Opcodes.PUTSTATIC)
							&& (member.access() & Opcodes.ACC_FINAL) != 0;
					if (!isPublic(member.access()) || finalWrite) entries.add(memberEntry(insn instanceof FieldInsnNode, member, finalWrite));
					apk.cls(member.owner()).ifPresent(owner -> {
						if (!isPublic(owner.access())) entries.add(classEntry(owner.name(), false));
					});
				}
			}

			// Extending and overriding: superclasses and overridden methods must be public and non-final.
			if (node.superName != null && apk.cls(node.superName).isPresent()) {
				entries.add(classEntry(node.superName, true));
				for (MethodNode method : node.methods) {
					if (method.name.startsWith("<") || (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0) continue;
					overridden(node.superName, method.name + method.desc, apk).ifPresent(m -> entries.add(memberEntry(false, m, true)));
				}
			}
		}
		return new ArrayList<>(entries);
	}

	private static Optional<MemberInfo> overridden(String superName, String key, ApkIndex apk) {
		Deque<String> queue = new ArrayDeque<>(List.of(superName));
		Set<String> seen = new HashSet<>();
		while (!queue.isEmpty()) {
			Optional<ClassInfo> cls = apk.cls(queue.poll());
			if (cls.isEmpty() || !seen.add(cls.get().name())) continue;
			MemberInfo m = cls.get().methods().get(key);
			if (m != null && (m.access() & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == 0) return Optional.of(m);
			if (cls.get().superName() != null) queue.add(cls.get().superName());
		}
		return Optional.empty();
	}

	private static boolean isPublic(int access) {
		return (access & Opcodes.ACC_PUBLIC) != 0;
	}

	private static AccessEntry classEntry(String internalName, boolean nonFinal) {
		return new AccessEntry(AccessEntry.Kind.CLASS, "L" + internalName + ";", null, null, nonFinal);
	}

	private static AccessEntry memberEntry(boolean field, MemberInfo m, boolean nonFinal) {
		return new AccessEntry(field ? AccessEntry.Kind.FIELD : AccessEntry.Kind.METHOD, "L" + m.owner() + ";", m.name(), m.desc(), nonFinal);
	}
}
