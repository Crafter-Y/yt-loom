package ytloom.build.ext;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import ytloom.build.apk.ApkIndex;
import ytloom.build.apk.MemberInfo;
import ytloom.build.apk.Resolution;
import ytloom.runtime.data.AccessEntry;
import ytloom.runtime.data.AccessorNames;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Routes calls and method references from our (official-name) classes to non-public APK methods through public static
 * accessors that the core patch adds to the declaring class ({@link AccessorNames}). The methods themselves stay
 * non-public: widening a private method breaks YouTube's own {@code invoke-direct} calls to it, and widening any
 * method can make an unrelated method of a subclass override it.
 *
 * <p>Constructors and {@code super} calls to non-private methods are left to the access list, which widens them.
 */
public final class AccessorRewriter {
	private AccessorRewriter() {
	}

	/** @param calls the methods that need an accessor, as {@link AccessEntry.Kind#CALL} entries */
	public record Result(Map<String, byte[]> classes, List<AccessEntry> calls) {
	}

	public static Result rewrite(Map<String, byte[]> officialClasses, ApkIndex apk, String prefixId) {
		TreeSet<AccessEntry> calls = new TreeSet<>();
		Map<String, byte[]> out = new TreeMap<>();
		officialClasses.forEach((name, bytes) -> {
			ClassNode node = new ClassNode();
			new ClassReader(bytes).accept(node, 0);
			boolean changed = false;
			for (MethodNode method : node.methods) {
				for (AbstractInsnNode insn : method.instructions) {
					if (insn instanceof MethodInsnNode call) {
						Target target = target(call.getOpcode() == Opcodes.INVOKESPECIAL, call.owner, call.name, call.desc, apk);
						if (target == null) continue;
						call.setOpcode(Opcodes.INVOKESTATIC);
						call.owner = target.owner;
						call.name = target.accessor(prefixId);
						call.desc = target.accessorDesc;
						call.itf = target.isInterface;
						calls.add(target.entry());
						changed = true;
					} else if (insn instanceof InvokeDynamicInsnNode indy) {
						for (int i = 0; i < indy.bsmArgs.length; i++) {
							if (!(indy.bsmArgs[i] instanceof Handle handle)) continue;
							int tag = handle.getTag();
							if (tag != Opcodes.H_INVOKEVIRTUAL && tag != Opcodes.H_INVOKESTATIC && tag != Opcodes.H_INVOKESPECIAL
									&& tag != Opcodes.H_INVOKEINTERFACE) continue;
							Target target = target(tag == Opcodes.H_INVOKESPECIAL, handle.getOwner(), handle.getName(), handle.getDesc(), apk);
							if (target == null) continue;
							indy.bsmArgs[i] = new Handle(Opcodes.H_INVOKESTATIC, target.owner, target.accessor(prefixId),
									target.accessorDesc, target.isInterface);
							calls.add(target.entry());
							changed = true;
						}
					}
				}
			}
			if (!changed) {
				out.put(name, bytes);
				return;
			}
			ClassWriter writer = new ClassWriter(0);
			node.accept(writer);
			out.put(name, writer.toByteArray());
		});
		return new Result(out, new ArrayList<>(calls));
	}

	private record Target(String owner, MemberInfo member, String accessorDesc, boolean isInterface) {
		String accessor(String prefixId) {
			return AccessorNames.of(prefixId, member.name(), member.desc());
		}

		AccessEntry entry() {
			return new AccessEntry(AccessEntry.Kind.CALL, "L" + owner + ";", member.name(), member.desc(), false);
		}
	}

	/** The accessor for this call, or null when the call needs none (public, not in the APK, or widened instead). */
	private static Target target(boolean special, String owner, String name, String desc, ApkIndex apk) {
		if (owner.startsWith("[") || name.startsWith("<")) return null;
		Resolution r = apk.resolveMethod(owner, name, desc);
		if (r.kind() != Resolution.Kind.FOUND) return null;
		MemberInfo member = r.member();
		int access = member.access();
		if ((access & Opcodes.ACC_PUBLIC) != 0) return null;
		boolean isPrivate = (access & Opcodes.ACC_PRIVATE) != 0;
		if (special && !isPrivate) return null; // super call: keeps its meaning only as invoke-super; widened instead
		boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;
		String declaring = member.owner();
		String accessorDesc = isStatic ? member.desc() : "(L" + declaring + ";" + member.desc().substring(1);
		boolean isInterface = apk.cls(declaring).map(c -> (c.access() & Opcodes.ACC_INTERFACE) != 0).orElse(false);
		return new Target(declaring, member, accessorDesc, isInterface);
	}
}
