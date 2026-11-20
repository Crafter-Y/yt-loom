package ytloom.build.ext;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import ytloom.build.apk.ApkIndex;
import ytloom.build.apk.ClassInfo;
import ytloom.build.apk.Resolution;
import ytloom.build.mappings.VersionMappings;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Finds references from our (named) classes to YouTube classes and members that don't exist in a version.
 * tiny-remapper would leave such names unchanged without complaint, and the app would crash at runtime.
 */
public final class ReferenceChecker {
	private ReferenceChecker() {
	}

	/**
	 * @param namedJarClasses classes of the compile version's named jar; with {@link VersionMappings#knowsNamedClass}
	 *                        these decide what is a YouTube reference
	 */
	public static List<String> check(Map<String, byte[]> namedClasses, Set<String> namedJarClasses, VersionMappings mappings,
			ApkIndex apk) {
		Set<String> problems = new LinkedHashSet<>();
		String version = mappings.version();
		for (Map.Entry<String, byte[]> entry : namedClasses.entrySet()) {
			String ours = entry.getKey().replace('/', '.');
			ClassNode node = new ClassNode();
			new ClassReader(entry.getValue()).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			Consumer<String> classRef = name -> {
				if (!isYoutube(name, namedJarClasses, mappings)) return;
				if (apk.cls(mappings.toOfficialClass(name)).isEmpty()) {
					problems.add(ours + " references " + name.replace('/', '.') + ", which does not exist in " + version);
				}
			};
			forEachClassRef(node, classRef);
			for (MethodNode method : node.methods) {
				for (AbstractInsnNode insn : method.instructions) {
					if (insn instanceof MethodInsnNode m) {
						checkMember(ours, m.owner, m.name, m.desc, true, namedJarClasses, mappings, apk, problems);
					} else if (insn instanceof FieldInsnNode f && !f.name.startsWith(FieldNames.PREFIX)) {
						checkMember(ours, f.owner, f.name, f.desc, false, namedJarClasses, mappings, apk, problems);
					} else if (insn instanceof InvokeDynamicInsnNode indy) {
						// Method references point at members; a lambda implements its interface's method.
						for (Object argument : indy.bsmArgs) {
							if (argument instanceof Handle h && h.getTag() >= Opcodes.H_INVOKEVIRTUAL) {
								checkMember(ours, h.getOwner(), h.getName(), h.getDesc(), true, namedJarClasses, mappings, apk, problems);
							}
						}
						if (ExtensionRemapper.isLambdaMetafactory(indy.bsm) && indy.bsmArgs.length > 0 && indy.bsmArgs[0] instanceof Type sam) {
							checkMember(ours, Type.getReturnType(indy.desc).getInternalName(), indy.name, sam.getDescriptor(), true,
									namedJarClasses, mappings, apk, problems);
						}
					}
				}
			}
		}
		return List.copyOf(problems);
	}

	static boolean isYoutube(String name, Set<String> namedJarClasses, VersionMappings mappings) {
		return namedJarClasses.contains(name) || mappings.knowsNamedClass(name);
	}

	private static void checkMember(String ours, String owner, String name, String desc, boolean method, Set<String> namedJarClasses,
			VersionMappings mappings, ApkIndex apk, Set<String> problems) {
		if (owner.startsWith("[") || !isYoutube(owner, namedJarClasses, mappings)) return;
		String officialOwner = mappings.toOfficialClass(owner);
		if (apk.cls(officialOwner).isEmpty()) return; // reported as a class reference
		String officialName = officialName(officialOwner, name, desc, method, mappings, apk).orElse(name);
		String officialDesc = mappings.officialDesc(desc);
		Resolution r = method ? apk.resolveMethod(officialOwner, officialName, officialDesc)
				: apk.resolveField(officialOwner, officialName, officialDesc);
		if (r.kind() == Resolution.Kind.MISSING) {
			problems.add(ours + " references " + owner.replace('/', '.') + "." + name + (method ? "" : ":") + desc
					+ ", which does not exist in " + mappings.version());
		}
	}

	/** The member's official name, looked up on the owner and then on its APK ancestors (members are inherited). */
	static Optional<String> officialName(String officialOwner, String name, String namedDesc, boolean method,
			VersionMappings mappings, ApkIndex apk) {
		Deque<String> queue = new ArrayDeque<>(List.of(officialOwner));
		Set<String> seen = new HashSet<>();
		while (!queue.isEmpty()) {
			String current = queue.poll();
			if (!seen.add(current)) continue;
			String namedOwner = mappings.toNamedClass(current);
			Optional<String> mapped = method ? mappings.officialMethodName(namedOwner, name, namedDesc)
					: mappings.officialFieldName(namedOwner, name, namedDesc);
			if (mapped.isPresent()) return mapped;
			Optional<ClassInfo> info = apk.cls(current);
			if (info.isEmpty()) continue;
			if (info.get().superName() != null) queue.add(info.get().superName());
			queue.addAll(info.get().interfaces());
		}
		return Optional.empty();
	}

	/** Every class named in signatures, instructions and constants of {@code node}. */
	static void forEachClassRef(ClassNode node, Consumer<String> consumer) {
		if (node.superName != null) consumer.accept(node.superName);
		node.interfaces.forEach(consumer);
		for (FieldNode field : node.fields) typeRefs(Type.getType(field.desc), consumer);
		for (MethodNode method : node.methods) {
			typeRefs(Type.getMethodType(method.desc), consumer);
			method.tryCatchBlocks.forEach(t -> {
				if (t.type != null) consumer.accept(t.type);
			});
			for (AbstractInsnNode insn : method.instructions) {
				if (insn instanceof TypeInsnNode t) typeRefs(t.desc.startsWith("[") ? Type.getType(t.desc) : Type.getObjectType(t.desc), consumer);
				else if (insn instanceof MethodInsnNode m) {
					typeRefs(m.owner.startsWith("[") ? Type.getType(m.owner) : Type.getObjectType(m.owner), consumer);
					typeRefs(Type.getMethodType(m.desc), consumer);
				} else if (insn instanceof FieldInsnNode f) {
					consumer.accept(f.owner);
					typeRefs(Type.getType(f.desc), consumer);
				} else if (insn instanceof LdcInsnNode l && l.cst instanceof Type t) typeRefs(t, consumer);
				else if (insn instanceof MultiANewArrayInsnNode a) typeRefs(Type.getType(a.desc), consumer);
			}
		}
	}

	private static void typeRefs(Type type, Consumer<String> consumer) {
		switch (type.getSort()) {
			case Type.ARRAY -> typeRefs(type.getElementType(), consumer);
			case Type.OBJECT -> consumer.accept(type.getInternalName());
			case Type.METHOD -> {
				for (Type t : type.getArgumentTypes()) typeRefs(t, consumer);
				typeRefs(type.getReturnType(), consumer);
			}
			default -> {
			}
		}
	}
}
