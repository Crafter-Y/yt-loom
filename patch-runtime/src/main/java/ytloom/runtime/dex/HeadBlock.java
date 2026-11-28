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
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;

import java.util.ArrayList;
import java.util.List;

/** One bridge call at a method's entry; enough to recognise and re-emit it. */
final class HeadBlock {
	final MethodReference bridge;
	final boolean cancellable;
	final String callbackType;

	HeadBlock(MethodReference bridge, boolean cancellable, String callbackType) {
		this.bridge = bridge;
		this.cancellable = cancellable;
		this.callbackType = callbackType;
	}

	/** Low registers the block needs at entry. */
	int required(String ret) {
		return !cancellable ? 0 : ret.equals("V") ? 1 : 2;
	}

	/** Inserts the block at index 0; it calls the bridge with the parameters in the top {@code params} registers. */
	void insert(MutableMethodImplementation impl, int params, String ret) {
		int firstParam = impl.getRegisterCount() - params;
		Label next = impl.newLabelForIndex(0);
		List<BuilderInstruction> code = new ArrayList<>();
		code.add(invokeStatic(bridge, firstParam, params));
		if (cancellable) {
			int flag = ret.equals("V") ? 0 : 1;
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
			code.add(new BuilderInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE, 0, 1,
					new ImmutableMethodReference(callbackType, "isCancelled", List.of(), "Z")));
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT, flag));
			code.add(new BuilderInstruction21t(Opcode.IF_EQZ, flag, next));
			code.addAll(cancelledReturn(callbackType, ret, 0, 0));
		}
		for (int i = 0; i < code.size(); i++) impl.addInstruction(i, code.get(i));
	}

	/** {@code invoke-static/range} over {@code count} registers from {@code first}; the empty form when there are none. */
	static BuilderInstruction invokeStatic(MethodReference method, int first, int count) {
		return count == 0 ? new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, method)
				: new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, first, count, method);
	}

	/** Reads the blocks at the start of the method into {@code blocks}; returns the index after them. */
	static int parse(List<? extends Instruction> instructions, List<HeadBlock> blocks) {
		int i = 0;
		while (i < instructions.size() && isBridgeCall(instructions.get(i))) {
			MethodReference bridge = (MethodReference) ((ReferenceInstruction) instructions.get(i)).getReference();
			boolean cancellable = i + 1 < instructions.size() && instructions.get(i + 1).getOpcode() == Opcode.MOVE_RESULT_OBJECT;
			if (!cancellable) {
				blocks.add(new HeadBlock(bridge, false, null));
				i++;
				continue;
			}
			String callback = ((MethodReference) ((ReferenceInstruction) instructions.get(i + 2)).getReference()).getDefiningClass();
			int j = i + 5; // after invoke, move-result-object, invoke-virtual, move-result, if-eqz
			while (j < instructions.size() && !isReturn(instructions.get(j).getOpcode())) j++;
			blocks.add(new HeadBlock(bridge, true, callback));
			i = j + 1;
		}
		return i;
	}

	/** A static call returning a yt-loom callback object: only our bridges do that. */
	private static boolean isBridgeCall(Instruction instruction) {
		Opcode op = instruction.getOpcode();
		if (op != Opcode.INVOKE_STATIC && op != Opcode.INVOKE_STATIC_RANGE) return false;
		String returnType = ((MethodReference) ((ReferenceInstruction) instruction).getReference()).getReturnType();
		return returnType.endsWith("/api/CallbackInfo;") || returnType.endsWith("/api/CallbackInfoReturnable;");
	}

	static boolean isReturn(Opcode op) {
		return op == Opcode.RETURN_VOID || op == Opcode.RETURN || op == Opcode.RETURN_WIDE || op == Opcode.RETURN_OBJECT;
	}

	/** The cancelled path: return the callback's value (0/false/null when unset) in the target's return type. */
	static List<BuilderInstruction> cancelledReturn(String callback, String ret, int callbackRegister, int valueRegister) {
		List<BuilderInstruction> code = new ArrayList<>();
		char c = ret.charAt(0);
		if (c == 'V') {
			code.add(new BuilderInstruction10x(Opcode.RETURN_VOID));
		} else if (c == 'L' || c == '[') {
			code.add(getter(callback, "getReturnValue", "Ljava/lang/Object;", callbackRegister));
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, valueRegister));
			if (!ret.equals("Ljava/lang/Object;")) {
				code.add(new BuilderInstruction21c(Opcode.CHECK_CAST, valueRegister, new ImmutableTypeReference(ret)));
			}
			code.add(new BuilderInstruction11x(Opcode.RETURN_OBJECT, valueRegister));
		} else if (c == 'J' || c == 'D') {
			code.add(getter(callback, "getReturnValue" + c, ret, callbackRegister));
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_WIDE, valueRegister));
			code.add(new BuilderInstruction11x(Opcode.RETURN_WIDE, valueRegister));
		} else {
			code.add(getter(callback, "getReturnValue" + c, ret, callbackRegister));
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT, valueRegister));
			code.add(new BuilderInstruction11x(Opcode.RETURN, valueRegister));
		}
		return code;
	}

	private static BuilderInstruction getter(String callback, String name, String type, int callbackRegister) {
		return new BuilderInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE, callbackRegister, 1,
				new ImmutableMethodReference(callback, name, List.of(), type));
	}
}
