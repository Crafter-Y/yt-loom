package ytloom.build.ext;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import ytloom.build.ApiNames;
import ytloom.build.resolve.CtorKind;
import ytloom.build.resolve.ResolvedInject;

import java.util.ArrayList;
import java.util.List;

/**
 * Writes {@code <mixin>$LoomBridge}: one public static method per inject that finds or creates the mixin instance
 * (held in a field the patch adds to the target), calls the handler and returns the callback object. The injected
 * code at the target's entry calls these methods with the target's own parameter registers.
 *
 * <pre>
 * static CallbackInfo inject$0(Player self, Video video) {
 *     M m = self.$loom$id$M;
 *     if (m == null) synchronized (M$LoomBridge.class) {
 *         m = self.$loom$id$M;
 *         if (m == null) self.$loom$id$M = m = new M(self);
 *     }
 *     CallbackInfo ci = new CallbackInfo("play", cancellable);
 *     m.onPlay(video, ci);
 *     return ci;
 * }
 * </pre>
 */
public final class BridgeGenerator {
	private BridgeGenerator() {
	}

	/** The bridge class of one mixin and its methods, one per inject. */
	public record Bridge(String name, byte[] classFile, List<BridgeMethod> methods) {
	}

	public static String bridgeName(String mixin) {
		return mixin + "$LoomBridge";
	}

	public static Bridge generate(String mixin, List<ResolvedInject> injects, ProjectPrefix prefix) {
		String bridge = bridgeName(mixin);
		Instance instance = new Instance(bridge, mixin, FieldNames.mixinField(prefix, mixin), "L" + mixin + ";");
		// Frames only merge the mixin type with null; no YouTube class hierarchy is needed.
		ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
			@Override
			protected String getCommonSuperClass(String type1, String type2) {
				return type1.equals(type2) ? type1 : "java/lang/Object";
			}
		};
		cw.visit(Opcodes.V11, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, bridge, null, "java/lang/Object", null);
		List<BridgeMethod> methods = new ArrayList<>();
		for (int i = 0; i < injects.size(); i++) {
			methods.add(generateMethod(cw, "inject$" + i, injects.get(i), instance));
		}
		cw.visitEnd();
		return new Bridge(bridge, cw.toByteArray(), List.copyOf(methods));
	}

	/** Names around the mixin instance of one bridge class. */
	private record Instance(String bridge, String mixin, String field, String mixinDesc) {
	}

	private static BridgeMethod generateMethod(ClassWriter cw, String name, ResolvedInject inject, Instance instance) {
		Type target = Type.getMethodType(inject.namedDesc());
		String callback = ApiNames.callback(target.getReturnType().getSort() == Type.VOID);
		List<Type> params = new ArrayList<>();
		if (!inject.isStatic()) params.add(Type.getObjectType(inject.namedOwner()));
		params.addAll(List.of(target.getArgumentTypes()));
		String desc = Type.getMethodDescriptor(Type.getObjectType(callback), params.toArray(Type[]::new));

		MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, name, desc, null, null);
		mv.visitCode();
		int mLocal = 0;
		for (Type p : params) mLocal += p.getSize();
		emitGetOrCreateInstance(mv, inject, instance, mLocal, mLocal + 1);
		emitHandlerCall(mv, inject, instance, target, callback, mLocal, mLocal + 2);
		mv.visitMaxs(0, 0);
		mv.visitEnd();
		return new BridgeMethod(instance.bridge(), name, desc, inject);
	}

	/** {@code m = <field>; if (m == null) synchronized (bridge class) { re-read; create and store if still null }} */
	private static void emitGetOrCreateInstance(MethodVisitor mv, ResolvedInject inject, Instance instance, int mLocal,
			int lockLocal) {
		String mixin = instance.mixin();
		loadField(mv, inject, instance);
		mv.visitVarInsn(Opcodes.ASTORE, mLocal);
		mv.visitVarInsn(Opcodes.ALOAD, mLocal);
		Label have = new Label();
		mv.visitJumpInsn(Opcodes.IFNONNULL, have);

		Label tryStart = new Label();
		Label tryEnd = new Label();
		Label handler = new Label();
		mv.visitTryCatchBlock(tryStart, tryEnd, handler, null);
		mv.visitLdcInsn(Type.getObjectType(instance.bridge()));
		mv.visitInsn(Opcodes.DUP);
		mv.visitVarInsn(Opcodes.ASTORE, lockLocal);
		mv.visitInsn(Opcodes.MONITORENTER);
		mv.visitLabel(tryStart);
		loadField(mv, inject, instance);
		mv.visitVarInsn(Opcodes.ASTORE, mLocal);
		mv.visitVarInsn(Opcodes.ALOAD, mLocal);
		Label unlock = new Label();
		mv.visitJumpInsn(Opcodes.IFNONNULL, unlock);
		mv.visitTypeInsn(Opcodes.NEW, mixin);
		mv.visitInsn(Opcodes.DUP);
		if (inject.ctor() == CtorKind.NO_ARG) {
			mv.visitMethodInsn(Opcodes.INVOKESPECIAL, mixin, "<init>", "()V", false);
		} else {
			mv.visitVarInsn(Opcodes.ALOAD, 0);
			String ctorDesc = inject.ctor() == CtorKind.TARGET ? "(L" + inject.namedOwner() + ";)V" : "(Ljava/lang/Object;)V";
			mv.visitMethodInsn(Opcodes.INVOKESPECIAL, mixin, "<init>", ctorDesc, false);
		}
		mv.visitVarInsn(Opcodes.ASTORE, mLocal);
		// The constructor may have run a target of this mixin on the same object (the monitor is reentrant) and
		// stored an instance already: keep that one, so the object never sees two instances.
		loadField(mv, inject, instance);
		mv.visitInsn(Opcodes.DUP);
		Label store = new Label();
		mv.visitJumpInsn(Opcodes.IFNULL, store);
		mv.visitVarInsn(Opcodes.ASTORE, mLocal);
		mv.visitJumpInsn(Opcodes.GOTO, unlock);
		mv.visitLabel(store);
		mv.visitInsn(Opcodes.POP);
		if (inject.isStatic()) {
			mv.visitVarInsn(Opcodes.ALOAD, mLocal);
			mv.visitFieldInsn(Opcodes.PUTSTATIC, inject.namedOwner(), instance.field(), instance.mixinDesc());
		} else {
			mv.visitVarInsn(Opcodes.ALOAD, 0);
			mv.visitVarInsn(Opcodes.ALOAD, mLocal);
			mv.visitFieldInsn(Opcodes.PUTFIELD, inject.namedOwner(), instance.field(), instance.mixinDesc());
		}
		mv.visitLabel(unlock);
		mv.visitVarInsn(Opcodes.ALOAD, lockLocal);
		mv.visitInsn(Opcodes.MONITOREXIT);
		mv.visitLabel(tryEnd);
		mv.visitJumpInsn(Opcodes.GOTO, have);
		mv.visitLabel(handler);
		mv.visitVarInsn(Opcodes.ALOAD, lockLocal);
		mv.visitInsn(Opcodes.MONITOREXIT);
		mv.visitInsn(Opcodes.ATHROW);
		mv.visitLabel(have);
	}

	/** {@code ci = new Callback(name, cancellable); m.handler(params…, ci); return ci} */
	private static void emitHandlerCall(MethodVisitor mv, ResolvedInject inject, Instance instance, Type target,
			String callback, int mLocal, int ciLocal) {
		mv.visitTypeInsn(Opcodes.NEW, callback);
		mv.visitInsn(Opcodes.DUP);
		mv.visitLdcInsn(inject.namedMethod());
		mv.visitInsn(inject.cancellable() ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
		mv.visitMethodInsn(Opcodes.INVOKESPECIAL, callback, "<init>", "(Ljava/lang/String;Z)V", false);
		mv.visitVarInsn(Opcodes.ASTORE, ciLocal);
		mv.visitVarInsn(Opcodes.ALOAD, mLocal);
		int slot = inject.isStatic() ? 0 : 1;
		for (Type p : target.getArgumentTypes()) {
			mv.visitVarInsn(p.getOpcode(Opcodes.ILOAD), slot);
			slot += p.getSize();
		}
		mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
		mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, instance.mixin(), inject.handlerName(), inject.handlerDesc(), false);
		mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
		mv.visitInsn(Opcodes.ARETURN);
	}

	private static void loadField(MethodVisitor mv, ResolvedInject inject, Instance instance) {
		if (inject.isStatic()) {
			mv.visitFieldInsn(Opcodes.GETSTATIC, inject.namedOwner(), instance.field(), instance.mixinDesc());
		} else {
			mv.visitVarInsn(Opcodes.ALOAD, 0);
			mv.visitFieldInsn(Opcodes.GETFIELD, inject.namedOwner(), instance.field(), instance.mixinDesc());
		}
	}
}
