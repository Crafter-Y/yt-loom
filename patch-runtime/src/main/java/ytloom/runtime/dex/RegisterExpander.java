package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction32x;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;

import java.util.ArrayList;
import java.util.List;

/**
 * Gives a method more local registers while its code keeps finding the parameters where it expects them.
 *
 * <p>Dalvik places parameters in the last registers, so raising the register count moves them up. Copies at index 0
 * move each parameter from its new register back into its old one. Adapted from revanced-patches
 * {@code BytecodeUtils.cloneMutable} / {@code cloneMutableAndPreserveParameters}
 * (patches/src/main/kotlin/app/revanced/util/BytecodeUtils.kt).
 */
public final class RegisterExpander {
	private RegisterExpander() {
	}

	/** @return a copy of {@code method}'s code with {@code extra} more registers and the parameter copies at index 0 */
	public static MutableMethodImplementation expand(Method method, int extra) {
		return expand(method, method.getImplementation(), extra);
	}

	/** As {@link #expand(Method, int)}, for {@code code} with {@code method}'s signature. */
	public static MutableMethodImplementation expand(Method method, MethodImplementation code, int extra) {
		int oldCount = code.getRegisterCount();
		MethodImplementation old = code;
		MutableMethodImplementation impl = new MutableMethodImplementation(new ImmutableMethodImplementation(
				oldCount + extra, old.getInstructions(), old.getTryBlocks(), old.getDebugItems()));
		List<BuilderInstruction32x> copies = new ArrayList<>();
		int oldReg = oldCount - parameterRegisters(method);
		if (!isStatic(method)) {
			copies.add(new BuilderInstruction32x(Opcode.MOVE_OBJECT_16, oldReg, oldReg + extra));
			oldReg++;
		}
		for (CharSequence type : method.getParameterTypes()) {
			char c = type.charAt(0);
			Opcode op = c == 'J' || c == 'D' ? Opcode.MOVE_WIDE_16 : c == 'L' || c == '[' ? Opcode.MOVE_OBJECT_16 : Opcode.MOVE_16;
			copies.add(new BuilderInstruction32x(op, oldReg, oldReg + extra));
			oldReg += op == Opcode.MOVE_WIDE_16 ? 2 : 1;
		}
		for (int i = 0; i < copies.size(); i++) impl.addInstruction(i, copies.get(i));
		return impl;
	}

	static boolean isStatic(Method method) {
		return (method.getAccessFlags() & 0x0008) != 0;
	}

	/** Registers the parameters take, including {@code this}. */
	static int parameterRegisters(Method method) {
		int count = isStatic(method) ? 0 : 1;
		for (CharSequence type : method.getParameterTypes()) {
			char c = type.charAt(0);
			count += c == 'J' || c == 'D' ? 2 : 1;
		}
		return count;
	}
}
