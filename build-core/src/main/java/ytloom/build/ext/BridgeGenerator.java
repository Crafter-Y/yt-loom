package ytloom.build.ext;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import ytloom.build.ApiNames;
import ytloom.build.model.InjectorKind;
import ytloom.build.resolve.CtorKind;
import ytloom.build.resolve.ResolvedInject;
import ytloom.build.resolve.SiteCall;
import ytloom.runtime.data.WrapNames;
import ytloom.runtime.sites.AtEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * Writes {@code <mixin>$LoomBridge}: one public static method per inject that finds or creates the mixin instance
 * (held in a field the patch adds to the target), calls the handler and returns the callback object. The injected
 * code calls these methods with the target's own parameter registers.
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
 *
 * At a return of a non-void target the bridge takes the returned value first and returns the value to return. Value
 * injectors take the value (or the selected call's receiver and arguments, which the bridge then calls) first and return
 * the handler's result.
 */
public final class BridgeGenerator {
	private BridgeGenerator() {
	}

	/** The bridge class of one mixin, its methods (one per inject) and the {@code Operation} classes they create. */
	public record Bridge(String name, byte[] classFile, List<BridgeMethod> methods, List<OperationGenerator.GeneratedClass> operations) {
	}

	public static String bridgeName(String mixin) {
		return mixin + "$LoomBridge";
	}

	public static Bridge generate(String mixin, List<ResolvedInject> injects, ProjectPrefix prefix) {
		String bridge = bridgeName(mixin);
		// Frames only merge the mixin type with null; no YouTube class hierarchy is needed.
		ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
			@Override
			protected String getCommonSuperClass(String type1, String type2) {
				return type1.equals(type2) ? type1 : "java/lang/Object";
			}
		};
		cw.visit(Opcodes.V11, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, bridge, null, "java/lang/Object", null);
		List<BridgeMethod> methods = new ArrayList<>();
		List<OperationGenerator.GeneratedClass> operations = new ArrayList<>();
		for (int i = 0; i < injects.size(); i++) {
			ResolvedInject inject = injects.get(i);
			Instance instance = new Instance(bridge, mixin, FieldNames.mixinField(prefix, mixin, inject.isStatic()), "L" + mixin + ";");
			boolean superCall = inject.kind() == InjectorKind.ADD && inject.argIndex() == 1;
			String operation = shape(inject) == Shape.WRAP || inject.kind() == InjectorKind.WRAP_METHOD || superCall
					? OperationGenerator.name(mixin, i) : null;
			if (shape(inject) == Shape.WRAP) operations.add(OperationGenerator.generate(mixin, i, inject));
			if (inject.kind() == InjectorKind.WRAP_METHOD) {
				operations.add(OperationGenerator.generateWrapped(mixin, i, inject, WrapNames.original(prefix.id(), bridge, "inject$" + i)));
			}
			if (superCall) {
				operations.add(OperationGenerator.generateWrapped(mixin, i, inject, WrapNames.superCall(prefix.id(), bridge, "inject$" + i)));
			}
			methods.add(generateMethod(cw, "inject$" + i, inject, instance, operation));
		}
		cw.visitEnd();
		return new Bridge(bridge, cw.toByteArray(), List.copyOf(methods), List.copyOf(operations));
	}

	/** Names around the mixin instance of one inject. */
	private record Instance(String bridge, String mixin, String field, String mixinDesc) {
	}

	/** Where a bridge method's parameters sit: leading values, {@code @Share}d refs, {@code self} (if any), the target's arguments. */
	private record Slots(int value, int shares, int self, int args, int free) {
	}

	/** The handler's parameters without its trailing {@code @Share} ones. */
	private static int handlerArgs(ResolvedInject inject) {
		return Type.getArgumentTypes(inject.handlerDesc()).length - inject.shares().size();
	}

	/** Loads the {@code @Share}d refs, the handler's last arguments. */
	private static void loadShares(MethodVisitor mv, ResolvedInject inject, Slots slots) {
		for (int i = 0; i < inject.shares().size(); i++) mv.visitVarInsn(Opcodes.ALOAD, slots.shares() + i);
	}

	/** Whether the bridge passes the returned value through, rather than returning the callback. */
	static boolean passesReturnValue(ResolvedInject inject) {
		AtEntry.Point point = inject.at().point();
		return inject.kind() == InjectorKind.INJECT && (point == AtEntry.Point.RETURN || point == AtEntry.Point.TAIL)
				&& Type.getMethodType(inject.namedDesc()).getReturnType().getSort() != Type.VOID;
	}

	/** What a bridge takes first and returns. */
	private enum Shape {
		/** {@code (self?, args…) → callback} */
		CALLBACK,
		/** {@code (returned, self?, args…) → value to return}, for {@code @Inject} at a return */
		RETURN_VALUE,
		/** {@code (value, self?, args…) → handler result} */
		VALUE,
		/** {@code (receiver?, call arguments…, self?, args…) → handler result}; the bridge performs the call or field read */
		SITE,
		/** As {@link #SITE}, but the handler gets the site values and an {@code Operation} instead of the result */
		WRAP,
		/** As {@link #WRAP} without the {@code Operation} */
		REDIRECT,
		/** {@code (site values…, self?, args…) → void}; the bridge performs the call or write when the handler returns true */
		CONDITION,
		/** As {@link #SITE}; the handler changes the site values before the bridge makes the call */
		ARGUMENTS,
		/** {@code (self?, args…) → handler result}; a {@code @WrapMethod} handler also gets an {@code Operation} on the moved body */
		METHOD
	}

	private static Shape shape(ResolvedInject inject) {
		if (inject.kind() == InjectorKind.INJECT) return passesReturnValue(inject) ? Shape.RETURN_VALUE : Shape.CALLBACK;
		if (inject.kind() == InjectorKind.WRAP_OPERATION) return Shape.WRAP;
		if (inject.kind() == InjectorKind.REDIRECT) return Shape.REDIRECT;
		if (inject.kind() == InjectorKind.WRAP_WITH_CONDITION) return Shape.CONDITION;
		if (inject.kind() == InjectorKind.OVERWRITE || inject.kind() == InjectorKind.WRAP_METHOD || inject.kind() == InjectorKind.ADD) {
			return Shape.METHOD;
		}
		if (inject.kind() == InjectorKind.MODIFY_ARG || inject.kind() == InjectorKind.MODIFY_ARGS
				|| inject.kind() == InjectorKind.MODIFY_RECEIVER) {
			return Shape.ARGUMENTS;
		}
		AtEntry.Point point = inject.at().point();
		return point == AtEntry.Point.INVOKE || point == AtEntry.Point.FIELD ? Shape.SITE : Shape.VALUE;
	}

	private static BridgeMethod generateMethod(ClassWriter cw, String name, ResolvedInject inject, Instance instance, String operation) {
		Type target = Type.getMethodType(inject.namedDesc());
		Type ret = target.getReturnType();
		Type handler = Type.getMethodType(inject.handlerDesc());
		Shape shape = shape(inject);
		String callback = ApiNames.callback(ret.getSort() == Type.VOID);
		List<Type> leading = switch (shape) {
			case CALLBACK, METHOD -> List.of();
			case RETURN_VALUE -> List.of(ret);
			case VALUE -> List.of(handler.getArgumentTypes()[0]);
			case SITE, WRAP, REDIRECT, CONDITION, ARGUMENTS -> inject.site().values();
		};
		Type returned = switch (shape) {
			case CALLBACK -> Type.getObjectType(callback);
			case RETURN_VALUE -> ret;
			case CONDITION -> Type.VOID_TYPE;
			case ARGUMENTS -> inject.site().result();
			default -> handler.getReturnType();
		};
		List<Type> params = new ArrayList<>(leading);
		for (int i = 0; i < inject.shares().size(); i++) params.add(Type.getObjectType(ApiNames.LOCAL_REF));
		if (!inject.isStatic()) params.add(Type.getObjectType(inject.namedOwner()));
		params.addAll(List.of(target.getArgumentTypes()));
		String desc = Type.getMethodDescriptor(returned, params.toArray(Type[]::new));

		int shares = 0;
		for (Type t : leading) shares += t.getSize();
		int self = shares + inject.shares().size();
		int args = self + (inject.isStatic() ? 0 : 1);
		int free = 0;
		for (Type p : params) free += p.getSize();
		Slots slots = new Slots(0, shares, self, args, free);

		MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, name, desc, null, null);
		mv.visitCode();
		int mLocal = slots.free();
		int valueLocal = 0;
		if (shape == Shape.SITE) {
			valueLocal = slots.free();
			mLocal = valueLocal + returned.getSize();
			emitSite(mv, inject.site(), leading);
			mv.visitVarInsn(returned.getOpcode(Opcodes.ISTORE), valueLocal);
		}
		if (!inject.staticHandler()) emitGetOrCreateInstance(mv, inject, instance, slots, mLocal, mLocal + 1);
		switch (shape) {
			case CALLBACK, RETURN_VALUE -> emitHandlerCall(mv, inject, instance, target, callback, slots, mLocal, mLocal + 2,
					shape == Shape.RETURN_VALUE);
			case WRAP, REDIRECT, CONDITION -> emitWrapHandler(mv, inject, instance, target, slots, mLocal, leading, operation, shape);
			case METHOD -> emitMethodHandler(mv, inject, instance, target, slots, mLocal, operation);
			case ARGUMENTS -> emitArgumentsHandler(mv, inject, instance, target, slots, mLocal, leading, returned);
			default -> emitValueHandler(mv, inject, instance, target, slots, mLocal, valueLocal, returned);
		}
		mv.visitMaxs(0, 0);
		mv.visitEnd();
		return new BridgeMethod(instance.bridge(), name, desc, inject);
	}

	/** Performs the selected call or field access with the bridge's leading parameters; leaves any result on the stack. */
	private static void emitSite(MethodVisitor mv, SiteCall site, List<Type> values) {
		emitSiteStart(mv, site);
		loadAll(mv, values, 0);
		emitSiteOp(mv, site);
	}

	/** A construction starts with {@code new; dup} before its arguments; other sites start with their operands. */
	static void emitSiteStart(MethodVisitor mv, SiteCall site) {
		if (!site.isConstruction()) return;
		mv.visitTypeInsn(Opcodes.NEW, site.owner());
		mv.visitInsn(Opcodes.DUP);
	}

	/** The call, field access or constructor call itself, with its operands on the stack. */
	static void emitSiteOp(MethodVisitor mv, SiteCall site) {
		if (site.isConstruction()) {
			mv.visitMethodInsn(Opcodes.INVOKESPECIAL, site.owner(), "<init>", site.desc(), false);
		} else if (site.isField()) {
			int opcode = site.isGet() ? (site.isStatic() ? Opcodes.GETSTATIC : Opcodes.GETFIELD)
					: (site.isStatic() ? Opcodes.PUTSTATIC : Opcodes.PUTFIELD);
			mv.visitFieldInsn(opcode, site.owner(), site.name(), site.desc());
		} else {
			int opcode = site.isStatic() ? Opcodes.INVOKESTATIC : site.isInterface() ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL;
			mv.visitMethodInsn(opcode, site.owner(), site.name(), site.desc(), site.isInterface());
		}
	}

	/** {@code return [m.]handler(args…[, new Op(self)])} */
	private static void emitMethodHandler(MethodVisitor mv, ResolvedInject inject, Instance instance, Type target, Slots slots,
			int mLocal, String operation) {
		if (!inject.staticHandler()) mv.visitVarInsn(Opcodes.ALOAD, mLocal);
		loadAll(mv, List.of(target.getArgumentTypes()), slots.args());
		if (operation != null) {
			mv.visitTypeInsn(Opcodes.NEW, operation);
			mv.visitInsn(Opcodes.DUP);
			if (inject.isStatic()) {
				mv.visitMethodInsn(Opcodes.INVOKESPECIAL, operation, "<init>", "()V", false);
			} else {
				mv.visitVarInsn(Opcodes.ALOAD, slots.self());
				mv.visitMethodInsn(Opcodes.INVOKESPECIAL, operation, "<init>", "(L" + inject.namedOwner() + ";)V", false);
			}
		}
		int opcode = inject.staticHandler() ? Opcodes.INVOKESTATIC : Opcodes.INVOKEVIRTUAL;
		mv.visitMethodInsn(opcode, instance.mixin(), inject.handlerName(), inject.handlerDesc(), false);
		mv.visitInsn(target.getReturnType().getOpcode(Opcodes.IRETURN));
	}

	/** Lets the handler change the site values in their slots, then makes the call with them and returns its result. */
	private static void emitArgumentsHandler(MethodVisitor mv, ResolvedInject inject, Instance instance, Type target, Slots slots,
			int mLocal, List<Type> values, Type result) {
		SiteCall site = inject.site();
		int receiver = site.isStatic() ? 0 : 1;
		int[] slotOf = new int[values.size()];
		int slot = 0;
		for (int i = 0; i < values.size(); i++) {
			slotOf[i] = slot;
			slot += values.get(i).getSize();
		}
		boolean withParams = handlerArgs(inject) > switch (inject.kind()) {
			case MODIFY_RECEIVER -> values.size();
			default -> 1;
		};
		if (!inject.staticHandler()) mv.visitVarInsn(Opcodes.ALOAD, mLocal);
		int argsLocal = mLocal + 2;
		switch (inject.kind()) {
			case MODIFY_ARG -> {
				int i = inject.argIndex() + receiver;
				mv.visitVarInsn(values.get(i).getOpcode(Opcodes.ILOAD), slotOf[i]);
			}
			case MODIFY_ARGS -> {
				StringBuilder types = new StringBuilder();
				mv.visitTypeInsn(Opcodes.NEW, ApiNames.ARGS);
				mv.visitInsn(Opcodes.DUP);
				for (int i = receiver; i < values.size(); i++) {
					char c = values.get(i).getDescriptor().charAt(0);
					types.append(c == '[' ? 'L' : c);
				}
				mv.visitLdcInsn(types.toString());
				mv.visitLdcInsn(values.size() - receiver);
				mv.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
				for (int i = receiver; i < values.size(); i++) {
					mv.visitInsn(Opcodes.DUP);
					mv.visitLdcInsn(i - receiver);
					mv.visitVarInsn(values.get(i).getOpcode(Opcodes.ILOAD), slotOf[i]);
					Boxing.box(mv, values.get(i));
					mv.visitInsn(Opcodes.AASTORE);
				}
				mv.visitMethodInsn(Opcodes.INVOKESPECIAL, ApiNames.ARGS, "<init>", "(Ljava/lang/String;[Ljava/lang/Object;)V", false);
				mv.visitInsn(Opcodes.DUP);
				mv.visitVarInsn(Opcodes.ASTORE, argsLocal);
			}
			default -> loadAll(mv, values, 0);
		}
		if (withParams) loadAll(mv, List.of(target.getArgumentTypes()), slots.args());
		loadShares(mv, inject, slots);
		int opcode = inject.staticHandler() ? Opcodes.INVOKESTATIC : Opcodes.INVOKEVIRTUAL;
		mv.visitMethodInsn(opcode, instance.mixin(), inject.handlerName(), inject.handlerDesc(), false);
		switch (inject.kind()) {
			case MODIFY_ARG -> {
				int i = inject.argIndex() + receiver;
				mv.visitVarInsn(values.get(i).getOpcode(Opcodes.ISTORE), slotOf[i]);
			}
			case MODIFY_ARGS -> {
				for (int i = receiver; i < values.size(); i++) {
					mv.visitVarInsn(Opcodes.ALOAD, argsLocal);
					mv.visitLdcInsn(i - receiver);
					mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, ApiNames.ARGS, "get", "(I)Ljava/lang/Object;", false);
					Boxing.unbox(mv, values.get(i));
					mv.visitVarInsn(values.get(i).getOpcode(Opcodes.ISTORE), slotOf[i]);
				}
			}
			default -> mv.visitVarInsn(Opcodes.ASTORE, slotOf[0]);
		}
		emitSite(mv, site, values);
		mv.visitInsn(result.getOpcode(Opcodes.IRETURN));
	}

	/** Loads {@code types} from consecutive slots starting at {@code slot}; returns the slot after them. */
	private static int loadAll(MethodVisitor mv, List<Type> types, int slot) {
		for (Type t : types) {
			mv.visitVarInsn(t.getOpcode(Opcodes.ILOAD), slot);
			slot += t.getSize();
		}
		return slot;
	}

	/** {@code return [m.]handler(site values…[, new Op()][, args…])}, or for a condition: {@code if (handler(…)) <site>; return}. */
	private static void emitWrapHandler(MethodVisitor mv, ResolvedInject inject, Instance instance, Type target, Slots slots,
			int mLocal, List<Type> values, String operation, Shape shape) {
		if (!inject.staticHandler()) mv.visitVarInsn(Opcodes.ALOAD, mLocal);
		loadAll(mv, values, 0);
		if (operation != null) {
			mv.visitTypeInsn(Opcodes.NEW, operation);
			mv.visitInsn(Opcodes.DUP);
			mv.visitMethodInsn(Opcodes.INVOKESPECIAL, operation, "<init>", "()V", false);
		}
		Type handler = Type.getMethodType(inject.handlerDesc());
		if (handlerArgs(inject) > values.size() + (operation != null ? 1 : 0)) {
			loadAll(mv, List.of(target.getArgumentTypes()), slots.args());
		}
		loadShares(mv, inject, slots);
		int opcode = inject.staticHandler() ? Opcodes.INVOKESTATIC : Opcodes.INVOKEVIRTUAL;
		mv.visitMethodInsn(opcode, instance.mixin(), inject.handlerName(), inject.handlerDesc(), false);
		if (shape != Shape.CONDITION) {
			mv.visitInsn(handler.getReturnType().getOpcode(Opcodes.IRETURN));
			return;
		}
		Label skip = new Label();
		mv.visitJumpInsn(Opcodes.IFEQ, skip);
		emitSite(mv, inject.site(), values);
		mv.visitLabel(skip);
		mv.visitInsn(Opcodes.RETURN);
	}

	/** {@code return [m.]handler(value[, args…])} */
	private static void emitValueHandler(MethodVisitor mv, ResolvedInject inject, Instance instance, Type target, Slots slots,
			int mLocal, int valueLocal, Type value) {
		if (!inject.staticHandler()) mv.visitVarInsn(Opcodes.ALOAD, mLocal);
		mv.visitVarInsn(value.getOpcode(Opcodes.ILOAD), valueLocal);
		if (handlerArgs(inject) > 1) loadAll(mv, List.of(target.getArgumentTypes()), slots.args());
		loadShares(mv, inject, slots);
		int opcode = inject.staticHandler() ? Opcodes.INVOKESTATIC : Opcodes.INVOKEVIRTUAL;
		mv.visitMethodInsn(opcode, instance.mixin(), inject.handlerName(), inject.handlerDesc(), false);
		mv.visitInsn(value.getOpcode(Opcodes.IRETURN));
	}

	/** {@code m = <field>; if (m == null) synchronized (bridge class) { re-read; create and store if still null }} */
	private static void emitGetOrCreateInstance(MethodVisitor mv, ResolvedInject inject, Instance instance, Slots slots, int mLocal,
			int lockLocal) {
		String mixin = instance.mixin();
		loadField(mv, inject, instance, slots);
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
		loadField(mv, inject, instance, slots);
		mv.visitVarInsn(Opcodes.ASTORE, mLocal);
		mv.visitVarInsn(Opcodes.ALOAD, mLocal);
		Label unlock = new Label();
		mv.visitJumpInsn(Opcodes.IFNONNULL, unlock);
		mv.visitTypeInsn(Opcodes.NEW, mixin);
		mv.visitInsn(Opcodes.DUP);
		if (inject.ctor() == CtorKind.NO_ARG) {
			mv.visitMethodInsn(Opcodes.INVOKESPECIAL, mixin, "<init>", "()V", false);
		} else {
			mv.visitVarInsn(Opcodes.ALOAD, slots.self());
			String ctorDesc = inject.ctor() == CtorKind.TARGET ? "(L" + inject.namedOwner() + ";)V" : "(Ljava/lang/Object;)V";
			mv.visitMethodInsn(Opcodes.INVOKESPECIAL, mixin, "<init>", ctorDesc, false);
		}
		mv.visitVarInsn(Opcodes.ASTORE, mLocal);
		// The constructor may have run a target of this mixin on the same object (the monitor is reentrant) and
		// stored an instance already: keep that one, so the object never sees two instances.
		loadField(mv, inject, instance, slots);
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
			mv.visitVarInsn(Opcodes.ALOAD, slots.self());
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

	/** {@code ci = new Callback(name, cancellable[, value]); [m.]handler(args…, ci); return ci} (or the value to return). */
	private static void emitHandlerCall(MethodVisitor mv, ResolvedInject inject, Instance instance, Type target, String callback,
			Slots slots, int mLocal, int ciLocal, boolean passValue) {
		Type ret = target.getReturnType();
		mv.visitTypeInsn(Opcodes.NEW, callback);
		mv.visitInsn(Opcodes.DUP);
		mv.visitLdcInsn(inject.namedMethod());
		mv.visitInsn(inject.cancellable() ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
		if (passValue) {
			mv.visitVarInsn(ret.getOpcode(Opcodes.ILOAD), slots.value());
			Boxing.box(mv, ret);
			mv.visitMethodInsn(Opcodes.INVOKESPECIAL, callback, "<init>", "(Ljava/lang/String;ZLjava/lang/Object;)V", false);
		} else {
			mv.visitMethodInsn(Opcodes.INVOKESPECIAL, callback, "<init>", "(Ljava/lang/String;Z)V", false);
		}
		mv.visitVarInsn(Opcodes.ASTORE, ciLocal);
		if (!inject.staticHandler()) mv.visitVarInsn(Opcodes.ALOAD, mLocal);
		int slot = slots.args();
		for (Type p : target.getArgumentTypes()) {
			mv.visitVarInsn(p.getOpcode(Opcodes.ILOAD), slot);
			slot += p.getSize();
		}
		mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
		loadShares(mv, inject, slots);
		if (inject.staticHandler()) {
			mv.visitMethodInsn(Opcodes.INVOKESTATIC, instance.mixin(), inject.handlerName(), inject.handlerDesc(), false);
		} else {
			mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, instance.mixin(), inject.handlerName(), inject.handlerDesc(), false);
		}
		mv.visitVarInsn(Opcodes.ALOAD, ciLocal);
		if (!passValue) {
			mv.visitInsn(Opcodes.ARETURN);
			return;
		}
		Boxing.returnValue(mv, callback, ret);
		mv.visitInsn(ret.getOpcode(Opcodes.IRETURN));
	}

	private static void loadField(MethodVisitor mv, ResolvedInject inject, Instance instance, Slots slots) {
		if (inject.isStatic()) {
			mv.visitFieldInsn(Opcodes.GETSTATIC, inject.namedOwner(), instance.field(), instance.mixinDesc());
		} else {
			mv.visitVarInsn(Opcodes.ALOAD, slots.self());
			mv.visitFieldInsn(Opcodes.GETFIELD, inject.namedOwner(), instance.field(), instance.mixinDesc());
		}
	}
}
