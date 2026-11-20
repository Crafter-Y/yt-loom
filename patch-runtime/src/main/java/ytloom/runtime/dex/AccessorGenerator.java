package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds a public static accessor for a non-public method, so the extension can call it without the method being
 * made public. Widening a private method would break YouTube's own {@code invoke-direct} calls to it, and widening
 * any non-public method could let an unrelated subclass method override it.
 *
 * <pre>
 * public static synthetic R accessor(Owner self, params…) {   // no self for static targets
 *     invoke-{direct|virtual|interface|static}/range {self, params…}, Owner->name(params…)R
 *     move-result* v0
 *     return* v0
 * }
 * </pre>
 */
public final class AccessorGenerator {
	private AccessorGenerator() {
	}

	public static Method generate(ClassDef owner, Method target, String accessorName) {
		boolean isStatic = AccessFlags.STATIC.isSet(target.getAccessFlags());
		List<String> params = new ArrayList<>();
		if (!isStatic) params.add(owner.getType());
		for (CharSequence p : target.getParameterTypes()) params.add(p.toString());
		int paramRegisters = 0;
		for (String p : params) paramRegisters += wide(p) ? 2 : 1;
		String ret = target.getReturnType();
		int result = ret.equals("V") ? 0 : wide(ret) ? 2 : 1;

		Opcode invoke = isStatic ? Opcode.INVOKE_STATIC_RANGE
				: AccessFlags.PRIVATE.isSet(target.getAccessFlags()) ? Opcode.INVOKE_DIRECT_RANGE
				: AccessFlags.INTERFACE.isSet(owner.getAccessFlags()) ? Opcode.INVOKE_INTERFACE_RANGE
				: Opcode.INVOKE_VIRTUAL_RANGE;
		MutableMethodImplementation impl = new MutableMethodImplementation(result + paramRegisters);
		List<CharSequence> targetParams = new ArrayList<>(target.getParameterTypes());
		List<BuilderInstruction> code = new ArrayList<>();
		code.add(new BuilderInstruction3rc(invoke, result, paramRegisters,
				new ImmutableMethodReference(owner.getType(), target.getName(), targetParams, ret)));
		if (result == 0) {
			code.add(new BuilderInstruction10x(Opcode.RETURN_VOID));
		} else if (ret.startsWith("L") || ret.startsWith("[")) {
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
			code.add(new BuilderInstruction11x(Opcode.RETURN_OBJECT, 0));
		} else if (result == 2) {
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_WIDE, 0));
			code.add(new BuilderInstruction11x(Opcode.RETURN_WIDE, 0));
		} else {
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
			code.add(new BuilderInstruction11x(Opcode.RETURN, 0));
		}
		code.forEach(impl::addInstruction);

		List<ImmutableMethodParameter> parameters = new ArrayList<>();
		for (String p : params) parameters.add(new ImmutableMethodParameter(p, null, null));
		int flags = AccessFlags.PUBLIC.getValue() | AccessFlags.STATIC.getValue() | AccessFlags.SYNTHETIC.getValue();
		return new ImmutableMethod(owner.getType(), accessorName, parameters, ret, flags, null, null, impl);
	}

	private static boolean wide(String type) {
		return type.equals("J") || type.equals("D");
	}
}
