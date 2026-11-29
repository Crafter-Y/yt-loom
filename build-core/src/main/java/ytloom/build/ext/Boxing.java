package ytloom.build.ext;

import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/** Bytecode for moving values between primitive and {@code Object} form. */
public final class Boxing {
	private Boxing() {
	}

	/** Boxes the primitive on the stack ({@code Integer.valueOf}, …); references stay as they are. */
	static void box(MethodVisitor mv, Type type) {
		if (type.getSort() == Type.OBJECT || type.getSort() == Type.ARRAY) return;
		Type boxed = boxed(type);
		mv.visitMethodInsn(Opcodes.INVOKESTATIC, boxed.getInternalName(), "valueOf",
				Type.getMethodDescriptor(boxed, type), false);
	}

	/** Turns the {@code Object} on the stack into {@code type}: a cast, or a cast plus {@code xValue()}. */
	static void unbox(MethodVisitor mv, Type type) {
		switch (type.getSort()) {
			case Type.OBJECT, Type.ARRAY -> {
				if (!type.getDescriptor().equals("Ljava/lang/Object;")) mv.visitTypeInsn(Opcodes.CHECKCAST, type.getInternalName());
			}
			case Type.BOOLEAN, Type.CHAR -> {
				Type boxed = boxed(type);
				mv.visitTypeInsn(Opcodes.CHECKCAST, boxed.getInternalName());
				mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, boxed.getInternalName(), type.getClassName() + "Value",
						Type.getMethodDescriptor(type), false);
			}
			default -> {
				mv.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Number");
				mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Number", type.getClassName() + "Value",
						Type.getMethodDescriptor(type), false);
			}
		}
	}

	/** With a {@code CallbackInfoReturnable} on the stack, leaves its return value in the target's return type. */
	static void returnValue(MethodVisitor mv, String callback, Type ret) {
		if (ret.getSort() == Type.OBJECT || ret.getSort() == Type.ARRAY) {
			mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, callback, "getReturnValue", "()Ljava/lang/Object;", false);
			unbox(mv, ret);
		} else {
			mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, callback, "getReturnValue" + ret.getDescriptor(),
					Type.getMethodDescriptor(ret), false);
		}
	}

	public static Type boxed(Type type) {
		return Type.getObjectType(switch (type.getSort()) {
			case Type.BOOLEAN -> "java/lang/Boolean";
			case Type.BYTE -> "java/lang/Byte";
			case Type.CHAR -> "java/lang/Character";
			case Type.SHORT -> "java/lang/Short";
			case Type.INT -> "java/lang/Integer";
			case Type.LONG -> "java/lang/Long";
			case Type.FLOAT -> "java/lang/Float";
			case Type.DOUBLE -> "java/lang/Double";
			default -> type.getInternalName();
		});
	}
}
