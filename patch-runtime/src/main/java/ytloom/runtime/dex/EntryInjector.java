package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;
import ytloom.runtime.data.InjectEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * Inserts a bridge call at the entry of a dex method, built from dexlib2 instructions (no smali text):
 *
 * <pre>
 * invoke-static/range {first param .. last param}, Bridge;->inject$0(...)LCallbackInfo;
 * move-result-object v0                   (cancellable only)
 * invoke-virtual {v0}, LCallbackInfo;->isCancelled()Z
 * move-result v1                          (void: v0)
 * if-eqz v1, :original
 * ...return the callback's value          (void: return-void)
 * :original
 * </pre>
 *
 * The inserted code precedes the original first instruction, which keeps its labels, so it never lies inside one of
 * the method's try ranges: an exception from the handler leaves the method.
 */
public final class EntryInjector {
	private EntryInjector() {
	}

	/** Free registers the injected code needs at method entry. */
	public static int requiredLocals(InjectEntry inject) {
		if (!inject.cancellable()) return 0;
		return returnType(inject.desc()).equals("V") ? 1 : 2;
	}

	public static Method inject(Method target, InjectEntry inject) {
		int required = requiredLocals(inject);
		int params = RegisterExpander.parameterRegisters(target);
		int locals = target.getImplementation().getRegisterCount() - params;
		MutableMethodImplementation impl = locals < required
				? RegisterExpander.expand(target, required - locals)
				: new MutableMethodImplementation(target.getImplementation());
		int registers = impl.getRegisterCount();
		int firstParam = registers - params;

		// The original code (or the parameter copies before it) starts at index 0; label it before inserting.
		Label original = impl.newLabelForIndex(0);

		List<BuilderInstruction> code = new ArrayList<>();
		ImmutableMethodReference bridge = new ImmutableMethodReference(inject.bridgeOwner(), inject.bridgeName(),
				parameterTypes(inject.bridgeDesc()), returnType(inject.bridgeDesc()));
		if (params == 0) {
			code.add(new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, bridge));
		} else {
			code.add(new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, firstParam, params, bridge));
		}

		if (inject.cancellable()) {
			String callback = inject.callbackType();
			String ret = returnType(inject.desc());
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
			code.add(new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 0, 0, 0, 0, 0,
					new ImmutableMethodReference(callback, "isCancelled", List.of(), "Z")));
			int flag = ret.equals("V") ? 0 : 1;
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT, flag));
			code.add(new BuilderInstruction21t(Opcode.IF_EQZ, flag, original));
			code.addAll(cancelledReturn(callback, ret));
		}
		for (int i = 0; i < code.size(); i++) impl.addInstruction(i, code.get(i));

		return new ImmutableMethod(target.getDefiningClass(), target.getName(), target.getParameters(), target.getReturnType(),
				target.getAccessFlags(), target.getAnnotations(), target.getHiddenApiRestrictions(), impl);
	}

	/** The cancelled path: return the callback's value in the target's return type (0/false/null when unset). */
	private static List<BuilderInstruction> cancelledReturn(String callback, String ret) {
		List<BuilderInstruction> code = new ArrayList<>();
		char c = ret.charAt(0);
		if (c == 'V') {
			code.add(new BuilderInstruction10x(Opcode.RETURN_VOID));
		} else if (c == 'L' || c == '[') {
			code.add(getter(callback, "getReturnValue", "Ljava/lang/Object;"));
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
			if (!ret.equals("Ljava/lang/Object;")) {
				code.add(new BuilderInstruction21c(Opcode.CHECK_CAST, 0, new ImmutableTypeReference(ret)));
			}
			code.add(new BuilderInstruction11x(Opcode.RETURN_OBJECT, 0));
		} else if (c == 'J' || c == 'D') {
			code.add(getter(callback, "getReturnValue" + c, ret));
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_WIDE, 0));
			code.add(new BuilderInstruction11x(Opcode.RETURN_WIDE, 0));
		} else {
			code.add(getter(callback, "getReturnValue" + c, ret));
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
			code.add(new BuilderInstruction11x(Opcode.RETURN, 0));
		}
		return code;
	}

	private static BuilderInstruction getter(String callback, String name, String type) {
		return new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 0, 0, 0, 0, 0,
				new ImmutableMethodReference(callback, name, List.of(), type));
	}

	static String returnType(String desc) {
		return desc.substring(desc.indexOf(')') + 1);
	}

	/** Parameter types of a dex method descriptor {@code (Lcom/a;IJ)V}. */
	static List<String> parameterTypes(String desc) {
		List<String> types = new ArrayList<>();
		int i = 1;
		while (desc.charAt(i) != ')') {
			int start = i;
			while (desc.charAt(i) == '[') i++;
			if (desc.charAt(i) == 'L') i = desc.indexOf(';', i);
			types.add(desc.substring(start, ++i));
		}
		return types;
	}
}
