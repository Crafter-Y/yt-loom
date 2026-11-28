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
