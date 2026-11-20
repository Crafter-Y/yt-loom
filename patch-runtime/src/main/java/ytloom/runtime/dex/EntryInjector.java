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
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction32x;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;
import ytloom.runtime.data.InjectEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * Inserts a bridge call at the entry of a dex method, built from dexlib2 instructions (no smali text). One block:
 *
 * <pre>
 * invoke-static/range {first param .. last param}, Bridge;->inject$0(...)LCallbackInfo;
 * move-result-object v0                   (cancellable only)
 * invoke-virtual {v0}, LCallbackInfo;->isCancelled()Z
 * move-result v1                          (void: v0)
 * if-eqz v1, :next
 * ...return the callback's value          (void: return-void)
 * :next
 * </pre>
 *
 * Blocks run in the order they were applied, as Mixin runs injects at the same point: a method that already holds
 * yt-loom blocks gets them stripped and re-emitted, followed by the new one, against one register layout. The blocks
 * precede the original first instruction, which keeps its labels, so they never lie inside one of the method's try
 * ranges: an exception from a handler leaves the method.
 */
public final class EntryInjector {
	private EntryInjector() {
	}

	/** Free registers the injected code of one inject needs at method entry. */
	public static int requiredLocals(InjectEntry inject) {
		if (!inject.cancellable()) return 0;
		return returnType(inject.desc()).equals("V") ? 1 : 2;
	}

	/** One bridge call; enough to re-emit it. */
	private static final class Block {
		final MethodReference bridge;
		final boolean cancellable;
		final String callbackType;

		Block(MethodReference bridge, boolean cancellable, String callbackType) {
			this.bridge = bridge;
			this.cancellable = cancellable;
			this.callbackType = callbackType;
		}

		int required(String ret) {
			return !cancellable ? 0 : ret.equals("V") ? 1 : 2;
		}
	}

	public static Method inject(Method target, InjectEntry inject) {
		String ret = target.getReturnType();
		int params = RegisterExpander.parameterRegisters(target);

		// Earlier yt-loom blocks (and the parameter copies of an earlier expansion) come off; the rest is the original.
		List<Instruction> instructions = new ArrayList<>();
		target.getImplementation().getInstructions().forEach(instructions::add);
		List<Block> blocks = new ArrayList<>();
		int index = parseBlocks(instructions, blocks);
		int delta = 0;
		int stripped = index;
		if (!blocks.isEmpty()) {
			int copies = copyCount(target);
			if (index + copies <= instructions.size() && isCopyRun(instructions, index, copies)) {
				delta = ((Instruction32x) instructions.get(index)).getRegisterB() - ((Instruction32x) instructions.get(index)).getRegisterA();
				stripped = index + copies;
			}
		}
		MethodImplementation base = strip(target.getImplementation(), stripped, delta);

		blocks.add(new Block(new ImmutableMethodReference(inject.bridgeOwner(), inject.bridgeName(),
				parameterTypes(inject.bridgeDesc()), returnType(inject.bridgeDesc())), inject.cancellable(), inject.callbackType()));
		int required = 0;
		for (Block b : blocks) required = Math.max(required, b.required(ret));
		int locals = base.getRegisterCount() - params;
		MutableMethodImplementation impl = locals < required
				? RegisterExpander.expand(target, base, required - locals)
				: new MutableMethodImplementation(base);

		// Last block first, each at index 0: every block then falls through to the one after it.
		for (int i = blocks.size() - 1; i >= 0; i--) insertBlock(impl, blocks.get(i), params, ret);

		return new ImmutableMethod(target.getDefiningClass(), target.getName(), target.getParameters(), target.getReturnType(),
				target.getAccessFlags(), target.getAnnotations(), target.getHiddenApiRestrictions(), impl);
	}

	private static void insertBlock(MutableMethodImplementation impl, Block block, int params, String ret) {
		int firstParam = impl.getRegisterCount() - params;
		Label next = impl.newLabelForIndex(0);
		List<BuilderInstruction> code = new ArrayList<>();
		if (params == 0) {
			code.add(new BuilderInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, block.bridge));
		} else {
			code.add(new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, firstParam, params, block.bridge));
		}
		if (block.cancellable) {
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
			code.add(new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 0, 0, 0, 0, 0,
					new ImmutableMethodReference(block.callbackType, "isCancelled", List.of(), "Z")));
			int flag = ret.equals("V") ? 0 : 1;
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT, flag));
			code.add(new BuilderInstruction21t(Opcode.IF_EQZ, flag, next));
			code.addAll(cancelledReturn(block.callbackType, ret));
		}
		for (int i = 0; i < code.size(); i++) impl.addInstruction(i, code.get(i));
	}

	/** Reads the yt-loom blocks at the start of the method; returns the index after them. */
	private static int parseBlocks(List<Instruction> instructions, List<Block> blocks) {
		int i = 0;
		while (i < instructions.size() && isBridgeCall(instructions.get(i))) {
			MethodReference bridge = (MethodReference) ((ReferenceInstruction) instructions.get(i)).getReference();
			boolean cancellable = i + 1 < instructions.size() && instructions.get(i + 1).getOpcode() == Opcode.MOVE_RESULT_OBJECT;
			if (!cancellable) {
				blocks.add(new Block(bridge, false, null));
				i++;
				continue;
			}
			String callback = ((MethodReference) ((ReferenceInstruction) instructions.get(i + 2)).getReference()).getDefiningClass();
			int j = i + 5; // after invoke, move-result-object, invoke-virtual, move-result, if-eqz
			while (j < instructions.size() && !isReturn(instructions.get(j).getOpcode())) j++;
			blocks.add(new Block(bridge, true, callback));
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

	private static boolean isReturn(Opcode op) {
		return op == Opcode.RETURN_VOID || op == Opcode.RETURN || op == Opcode.RETURN_WIDE || op == Opcode.RETURN_OBJECT;
	}

	/** Number of parameter copies an expansion inserts: one per parameter, plus {@code this}. */
	private static int copyCount(Method method) {
		int count = RegisterExpander.isStatic(method) ? 0 : 1;
		for (CharSequence ignored : method.getParameterTypes()) count++;
		return count;
	}

	private static boolean isCopyRun(List<Instruction> instructions, int from, int count) {
		if (count == 0) return false;
		Integer delta = null;
		for (int i = from; i < from + count; i++) {
			Opcode op = instructions.get(i).getOpcode();
			if (op != Opcode.MOVE_16 && op != Opcode.MOVE_WIDE_16 && op != Opcode.MOVE_OBJECT_16) return false;
			Instruction32x move = (Instruction32x) instructions.get(i);
			int d = move.getRegisterB() - move.getRegisterA();
			if (d <= 0 || (delta != null && d != delta)) return false;
			delta = d;
		}
		return true;
	}

	/** The implementation without its first {@code count} instructions and with {@code delta} fewer registers. */
	private static MethodImplementation strip(MethodImplementation impl, int count, int delta) {
		if (count == 0) return impl;
		MutableMethodImplementation mutable = new MutableMethodImplementation(impl);
		for (int i = 0; i < count; i++) mutable.removeInstruction(0);
		return new ImmutableMethodImplementation(impl.getRegisterCount() - delta, mutable.getInstructions(),
				mutable.getTryBlocks(), mutable.getDebugItems());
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
