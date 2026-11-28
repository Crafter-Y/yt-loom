package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;

import java.util.List;

/** Replaces a method's body with a bridge call, for {@code @Overwrite} and {@code @WrapMethod}. */
public final class MethodWrapper {
	private MethodWrapper() {
	}

	/** The method with a body that returns {@code bridge(this?, params…)}. */
	public static Method overwrite(Method target, MethodReference bridge) {
		int params = MethodFrame.parameterRegisters(target);
		String ret = target.getReturnType();
		int result = ret.equals("V") ? 0 : SiteEdits.width(ret);
		MutableMethodImplementation impl = new MutableMethodImplementation(result + params);
		impl.addInstruction(HeadBlock.invokeStatic(bridge, result, params));
		if (result == 0) {
			impl.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
		} else {
			char c = ret.charAt(0);
			boolean object = c == 'L' || c == '[';
			impl.addInstruction(new BuilderInstruction11x(result == 2 ? Opcode.MOVE_RESULT_WIDE : object ? Opcode.MOVE_RESULT_OBJECT : Opcode.MOVE_RESULT, 0));
			impl.addInstruction(new BuilderInstruction11x(result == 2 ? Opcode.RETURN_WIDE : object ? Opcode.RETURN_OBJECT : Opcode.RETURN, 0));
		}
		return new ImmutableMethod(target.getDefiningClass(), target.getName(), target.getParameters(), target.getReturnType(),
				target.getAccessFlags(), target.getAnnotations(), target.getHiddenApiRestrictions(), impl);
	}

	/** The overwritten method and, under {@code originalName}, the original body as a public method the bridge's operation calls. */
	public static List<Method> wrap(Method target, MethodReference bridge, String originalName) {
		int flags = (target.getAccessFlags() & ~(AccessFlags.PRIVATE.getValue() | AccessFlags.PROTECTED.getValue()))
				| AccessFlags.PUBLIC.getValue() | AccessFlags.SYNTHETIC.getValue();
		Method original = new ImmutableMethod(target.getDefiningClass(), originalName, target.getParameters(), target.getReturnType(),
				flags, null, null, target.getImplementation());
		return List.of(overwrite(target, bridge), original);
	}
}
