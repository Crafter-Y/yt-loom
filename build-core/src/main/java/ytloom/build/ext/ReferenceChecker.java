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
import ytloom.build.apk.Resolution;
import ytloom.build.mappings.VersionMappings;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Finds references from our (named) classes to YouTube classes and members that don't exist in a version. The
 * remapper leaves such names unchanged, and the app would crash at runtime.
 */
public final class ReferenceChecker {
	private final Set<String> namedJarClasses;
	private final VersionMappings mappings;
	private final ApkIndex apk;
	private final Set<String> problems = new LinkedHashSet<>();

	private ReferenceChecker(Set<String> namedJarClasses, VersionMappings mappings, ApkIndex apk) {
		this.namedJarClasses = namedJarClasses;
		this.mappings = mappings;
		this.apk = apk;
	}

	/**
	 * @param namedJarClasses classes of the compile version's named jar; with {@link VersionMappings#knowsNamedClass}
	 *                        these decide what is a YouTube reference
	 */
	public static List<String> check(Map<String, byte[]> namedClasses, Set<String> namedJarClasses, VersionMappings mappings,
			ApkIndex apk) {
		ReferenceChecker checker = new ReferenceChecker(namedJarClasses, mappings, apk);
		namedClasses.forEach(checker::checkClass);
		return List.copyOf(checker.problems);
	}

	private void checkClass(String internalName, byte[] bytes) {
		String ours = internalName.replace('/', '.');
		ClassNode node = new ClassNode();
		new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		forEachClassRef(node, name -> checkClassRef(ours, name));
		for (MethodNode method : node.methods) {
			for (AbstractInsnNode insn : method.instructions) {
				switch (insn) {
					case MethodInsnNode m when !m.name.startsWith(FieldNames.PREFIX) -> checkMember(ours, m.owner, m.name, m.desc, true);
					case FieldInsnNode f when !f.name.startsWith(FieldNames.PREFIX) -> checkMember(ours, f.owner, f.name, f.desc, false);
					case InvokeDynamicInsnNode indy -> {
						// Method references point at members; a lambda implements its interface's method.
						for (Object argument : indy.bsmArgs) {
							if (argument instanceof Handle h && h.getTag() >= Opcodes.H_INVOKEVIRTUAL) {
								checkMember(ours, h.getOwner(), h.getName(), h.getDesc(), true);
							}
						}
						if (ExtensionRemapper.isLambdaMetafactory(indy.bsm) && indy.bsmArgs.length > 0 && indy.bsmArgs[0] instanceof Type sam) {
							checkMember(ours, Type.getReturnType(indy.desc).getInternalName(), indy.name, sam.getDescriptor(), true);
						}
					}
					default -> {
					}
				}
			}
		}
	}

	private boolean isYoutube(String name) {
		return namedJarClasses.contains(name) || mappings.knowsNamedClass(name);
	}

	private void checkClassRef(String ours, String name) {
		if (isYoutube(name) && apk.cls(mappings.toOfficialClass(name)).isEmpty()) {
			problems.add(ours + " references " + name.replace('/', '.') + ", which does not exist in " + mappings.version());
		}
	}

	private void checkMember(String ours, String owner, String name, String desc, boolean method) {
		if (owner.startsWith("[") || !isYoutube(owner)) return;
		String officialOwner = mappings.toOfficialClass(owner);
		if (apk.cls(officialOwner).isEmpty()) return; // reported as a class reference
		String officialName = officialName(officialOwner, name, desc, method).orElse(name);
		String officialDesc = mappings.officialDesc(desc);
		Resolution r = method ? apk.resolveMethod(officialOwner, officialName, officialDesc)
				: apk.resolveField(officialOwner, officialName, officialDesc);
		if (r.kind() == Resolution.Kind.MISSING) {
			problems.add(ours + " references " + owner.replace('/', '.') + "." + name + (method ? "" : ":") + desc
					+ ", which does not exist in " + mappings.version());
		}
	}

	/** The member's official name, looked up on the owner and then on its APK ancestors (members are inherited). */
	private Optional<String> officialName(String officialOwner, String name, String namedDesc, boolean method) {
		for (String current : apk.ancestors(officialOwner)) {
			String namedOwner = mappings.toNamedClass(current);
			Optional<String> mapped = method ? mappings.officialMethodName(namedOwner, name, namedDesc)
					: mappings.officialFieldName(namedOwner, name, namedDesc);
			if (mapped.isPresent()) return mapped;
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
				switch (insn) {
					case TypeInsnNode t -> typeRefs(t.desc.startsWith("[") ? Type.getType(t.desc) : Type.getObjectType(t.desc), consumer);
					case MethodInsnNode m -> {
						typeRefs(m.owner.startsWith("[") ? Type.getType(m.owner) : Type.getObjectType(m.owner), consumer);
						typeRefs(Type.getMethodType(m.desc), consumer);
					}
					case FieldInsnNode f -> {
						consumer.accept(f.owner);
						typeRefs(Type.getType(f.desc), consumer);
					}
					case LdcInsnNode l when l.cst instanceof Type t -> typeRefs(t, consumer);
					case MultiANewArrayInsnNode a -> typeRefs(Type.getType(a.desc), consumer);
					default -> {
					}
				}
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
