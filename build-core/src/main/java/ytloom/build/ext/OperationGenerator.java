package ytloom.build.ext;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import ytloom.build.ApiNames;
import ytloom.build.resolve.ResolvedInject;
import ytloom.build.resolve.SiteCall;

import java.util.List;

/** Writes {@code <mixin>$LoomOp$<n>}: an {@code Operation} whose {@code call(args…)} performs one inject's original call or field access. */
public final class OperationGenerator {
	private OperationGenerator() {
	}

	/** A generated class in named space. */
	public record GeneratedClass(String name, byte[] bytes) {
	}

	public static String name(String mixin, int index) {
		return mixin + "$LoomOp$" + index;
	}

	/** For {@code @WrapMethod}: holds the target object (unless static) and calls the moved body {@code original} on it. */
	public static GeneratedClass generateWrapped(String mixin, int index, ResolvedInject inject, String original) {
		String name = name(mixin, index);
		String ownerDesc = "L" + inject.namedOwner() + ";";
		ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		cw.visit(Opcodes.V11, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, name, null, "java/lang/Object",
				new String[]{ApiNames.OPERATION});
		if (!inject.isStatic()) cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "self", ownerDesc, null, null).visitEnd();
		MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", inject.isStatic() ? "()V" : "(" + ownerDesc + ")V", null, null);
		init.visitCode();
		init.visitVarInsn(Opcodes.ALOAD, 0);
		init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
		if (!inject.isStatic()) {
			init.visitVarInsn(Opcodes.ALOAD, 0);
			init.visitVarInsn(Opcodes.ALOAD, 1);
			init.visitFieldInsn(Opcodes.PUTFIELD, name, "self", ownerDesc);
		}
		init.visitInsn(Opcodes.RETURN);
		init.visitMaxs(0, 0);
		init.visitEnd();

		MethodVisitor call = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_VARARGS, "call", "([Ljava/lang/Object;)Ljava/lang/Object;", null, null);
		call.visitCode();
		if (!inject.isStatic()) {
			call.visitVarInsn(Opcodes.ALOAD, 0);
			call.visitFieldInsn(Opcodes.GETFIELD, name, "self", ownerDesc);
		}
		Type target = Type.getMethodType(inject.namedDesc());
		Type[] args = target.getArgumentTypes();
		for (int i = 0; i < args.length; i++) {
			call.visitVarInsn(Opcodes.ALOAD, 1);
			call.visitLdcInsn(i);
			call.visitInsn(Opcodes.AALOAD);
			Boxing.unbox(call, args[i]);
		}
		call.visitMethodInsn(inject.isStatic() ? Opcodes.INVOKESTATIC : Opcodes.INVOKEVIRTUAL, inject.namedOwner(), original,
				inject.namedDesc(), false);
		if (target.getReturnType().getSort() == Type.VOID) call.visitInsn(Opcodes.ACONST_NULL);
		else Boxing.box(call, target.getReturnType());
		call.visitInsn(Opcodes.ARETURN);
		call.visitMaxs(0, 0);
		call.visitEnd();
		cw.visitEnd();
		return new GeneratedClass(name, cw.toByteArray());
	}

	public static GeneratedClass generate(String mixin, int index, ResolvedInject inject) {
		String name = name(mixin, index);
		SiteCall site = inject.site();
		ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		cw.visit(Opcodes.V11, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, name, null, "java/lang/Object",
				new String[]{ApiNames.OPERATION});
		MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
		init.visitCode();
		init.visitVarInsn(Opcodes.ALOAD, 0);
		init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
		init.visitInsn(Opcodes.RETURN);
		init.visitMaxs(0, 0);
		init.visitEnd();

		MethodVisitor call = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_VARARGS, "call", "([Ljava/lang/Object;)Ljava/lang/Object;", null, null);
		call.visitCode();
		List<Type> values = site.values();
		BridgeGenerator.emitSiteStart(call, site);
		for (int i = 0; i < values.size(); i++) {
			call.visitVarInsn(Opcodes.ALOAD, 1);
			call.visitLdcInsn(i);
			call.visitInsn(Opcodes.AALOAD);
			Boxing.unbox(call, values.get(i));
		}
		BridgeGenerator.emitSiteOp(call, site);
		Type result = site.result();
		if (result.getSort() == Type.VOID) call.visitInsn(Opcodes.ACONST_NULL);
		else Boxing.box(call, result);
		call.visitInsn(Opcodes.ARETURN);
		call.visitMaxs(0, 0);
		call.visitEnd();
		cw.visitEnd();
		return new GeneratedClass(name, cw.toByteArray());
	}
}
