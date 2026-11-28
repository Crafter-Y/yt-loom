package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction32x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import ytloom.runtime.LoomPatchException;

import java.util.ArrayList;
import java.util.List;

/** Mid-method edits on a {@link MethodFrame}; every bridge gets {@code (site values…, [this], parameters…)}. */
public final class SiteEdits {
	private SiteEdits() {
	}

	/** Replaces a call with a bridge call taking the call's receiver and arguments; its {@code move-result} stays valid. */
	public static void replaceInvoke(MethodFrame f, int index, MethodReference bridge) {
		BuilderInstruction site = f.code().getInstructions().get(index);
		MethodReference called = (MethodReference) ((ReferenceInstruction) site).getReference();
		List<String> types = new ArrayList<>();
		if (!site.getOpcode().name().startsWith("INVOKE_STATIC")) types.add(called.getDefiningClass());
		for (CharSequence t : called.getParameterTypes()) types.add(t.toString());
		int[] registers = registers(site);
		int start = f.bodyStart();
		int s = scratch(f, registers.length);
		index += f.bodyStart() - start;
		List<BuilderInstruction> code = new ArrayList<>();
		int offset = 0;
		for (String type : types) {
			code.add(move(type, s + offset, registers[offset]));
			offset += width(type);
		}
		code.addAll(callBridge(f, bridge, s));
		replace(f.code(), index, code);
	}

	/** Lets the bridge build the object: {@code new-instance} becomes a nop, {@code <init>} a bridge call whose result takes its register. */
	public static void replaceConstruction(MethodFrame f, int newIndex, int initIndex, MethodReference bridge) {
		BuilderInstruction init = f.code().getInstructions().get(initIndex);
		MethodReference constructor = (MethodReference) ((ReferenceInstruction) init).getReference();
		int[] registers = registers(init);
		int object = registers[0];
		int start = f.bodyStart();
		int s = scratch(f, registers.length - 1);
		int shift = f.bodyStart() - start;
		List<BuilderInstruction> code = new ArrayList<>();
		int offset = 0;
		for (CharSequence type : constructor.getParameterTypes()) {
			code.add(move(type.toString(), s + offset, registers[1 + offset]));
			offset += width(type.toString());
		}
		code.addAll(callBridge(f, bridge, s));
		code.add(moveResult("L", object));
		replace(f.code(), initIndex + shift, code);
		f.code().replaceInstruction(newIndex + shift, new BuilderInstruction10x(Opcode.NOP));
	}

	/** Replaces a field access with a bridge call taking the object (instance fields) and, for puts, the value. */
	public static void replaceFieldAccess(MethodFrame f, int index, MethodReference bridge) {
		BuilderInstruction site = f.code().getInstructions().get(index);
		String type = ((FieldReference) ((ReferenceInstruction) site).getReference()).getType();
		String name = site.getOpcode().name();
		boolean instance = name.startsWith("I");
		boolean put = name.startsWith("IPUT") || name.startsWith("SPUT");
		int value = ((OneRegisterInstruction) site).getRegisterA();
		int start = f.bodyStart();
		int s = scratch(f, (instance ? 1 : 0) + (put ? width(type) : 0));
		index += f.bodyStart() - start;
		List<BuilderInstruction> code = new ArrayList<>();
		if (instance) code.add(move("L", s, ((TwoRegisterInstruction) site).getRegisterB()));
		if (put) code.add(move(type, s + (instance ? 1 : 0), value));
		code.addAll(callBridge(f, bridge, s));
		if (!put) code.add(moveResult(type, value));
		replace(f.code(), index, code);
	}

	/** After {@code index}, passes {@code register} (of {@code type}) through {@code bridge(value, …) → value}. */
	public static void passValueAfter(MethodFrame f, int index, int register, String type, MethodReference bridge) {
		int start = f.bodyStart();
		int s = scratch(f, width(type));
		int at = index + f.bodyStart() - start + 1;
		List<BuilderInstruction> code = valueThrough(f, bridge, type, s, register);
		for (int i = 0; i < code.size(); i++) f.code().addInstruction(at + i, code.get(i));
	}

	/** Before a return, passes the returned value through {@code bridge(value, …) → value}. */
	public static void passReturnValue(MethodFrame f, int returnIndex, MethodReference bridge) {
		String type = f.returnType();
		int register = ((OneRegisterInstruction) f.code().getInstructions().get(returnIndex)).getRegisterA();
		int start = f.bodyStart();
		int s = scratch(f, width(type));
		insertBefore(f.code(), returnIndex + f.bodyStart() - start,
				valueThrough(f, bridge, type, s, register));
	}

	/** Calls {@code bridge(…)} before {@code index}; when cancellable, returns from the method if the callback was cancelled. */
	public static void callAt(MethodFrame f, int index, MethodReference bridge, String callbackType, boolean cancellable,
			String returnType) {
		call(f, index, false, bridge, callbackType, cancellable, returnType);
	}

	/** As {@link #callAt}, right after {@code index}; jumps to the next instruction skip the call. */
	public static void callAfter(MethodFrame f, int index, MethodReference bridge, String callbackType, boolean cancellable,
			String returnType) {
		call(f, index, true, bridge, callbackType, cancellable, returnType);
	}

	private static void call(MethodFrame f, int index, boolean after, MethodReference bridge, String callbackType,
			boolean cancellable, String returnType) {
		int start = f.bodyStart();
		int s = scratch(f, cancellable ? 3 : 1);
		int at = index + f.bodyStart() - start + (after ? 1 : 0);
		List<BuilderInstruction> code = new ArrayList<>();
		code.addAll(callBridge(f, bridge, f.paramStart() - f.passed().length));
		int branch = -1;
		if (cancellable) {
			if (s + 2 > 255) throw new LoomPatchException("too many registers for a cancellable inject in " + f.describe());
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, s));
			code.add(new BuilderInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE, s, 1,
					new ImmutableMethodReference(callbackType, "isCancelled", List.of(), "Z")));
			code.add(new BuilderInstruction11x(Opcode.MOVE_RESULT, s + 1));
			branch = code.size();
			code.add(new BuilderInstruction10x(Opcode.NOP));
			code.addAll(HeadBlock.cancelledReturn(callbackType, returnType, s, s + 1));
		}
		if (after) {
			for (int i = 0; i < code.size(); i++) f.code().addInstruction(at + i, code.get(i));
		} else {
			insertBefore(f.code(), at, code);
		}
		if (branch >= 0) {
			Label next = f.code().newLabelForIndex(at + code.size());
			f.code().replaceInstruction(at + branch, new BuilderInstruction21t(Opcode.IF_EQZ, s + 1, next));
		}
	}

	/** {@code count} scratch registers for site values, plus room for the passed shares right below the parameters. */
	private static int scratch(MethodFrame f, int count) {
		return f.scratchBelowParams(count + f.passed().length);
	}

	/** Copies the passed shares right below the parameters, then {@code invoke-static/range {from .. last parameter}}. */
	private static List<BuilderInstruction> callBridge(MethodFrame f, MethodReference bridge, int from) {
		List<BuilderInstruction> code = new ArrayList<>();
		int[] shares = f.passed();
		int sharesAt = f.paramStart() - shares.length;
		for (int i = 0; i < shares.length; i++) code.add(new BuilderInstruction32x(Opcode.MOVE_OBJECT_16, sharesAt + i, shares[i]));
		int count = f.code().getRegisterCount() - from;
		if (count > 255) throw new LoomPatchException("too many registers for a bridge call in " + f.describe());
		code.add(HeadBlock.invokeStatic(bridge, from, count));
		return code;
	}

	/** {@code register} through {@code bridge(value, …) → value}. */
	private static List<BuilderInstruction> valueThrough(MethodFrame f, MethodReference bridge, String type, int s, int register) {
		List<BuilderInstruction> code = new ArrayList<>();
		code.add(move(type, s, register));
		code.addAll(callBridge(f, bridge, s));
		code.add(moveResult(type, register));
		return code;
	}

	/** Puts {@code code} in place of the instruction at {@code index}, keeping its labels on the first new one. */
	private static void replace(MutableMethodImplementation impl, int index, List<BuilderInstruction> code) {
		impl.replaceInstruction(index, code.get(0));
		for (int i = 1; i < code.size(); i++) impl.addInstruction(index + i, code.get(i));
	}

	/** Puts {@code code} before the instruction at {@code index}; jumps to that instruction now run {@code code} first. */
	private static void insertBefore(MutableMethodImplementation impl, int index, List<BuilderInstruction> code) {
		BuilderInstruction original = impl.getInstructions().get(index);
		replace(impl, index, code);
		impl.addInstruction(index + code.size(), original);
	}

	private static int[] registers(BuilderInstruction insn) {
		if (insn instanceof RegisterRangeInstruction) {
			RegisterRangeInstruction range = (RegisterRangeInstruction) insn;
			int[] r = new int[range.getRegisterCount()];
			for (int i = 0; i < r.length; i++) r[i] = range.getStartRegister() + i;
			return r;
		}
		FiveRegisterInstruction five = (FiveRegisterInstruction) insn;
		int[] all = {five.getRegisterC(), five.getRegisterD(), five.getRegisterE(), five.getRegisterF(), five.getRegisterG()};
		int[] r = new int[five.getRegisterCount()];
		System.arraycopy(all, 0, r, 0, r.length);
		return r;
	}

	static int width(String type) {
		char c = type.charAt(0);
		return c == 'J' || c == 'D' ? 2 : 1;
	}

	private static BuilderInstruction move(String type, int dest, int src) {
		char c = type.charAt(0);
		Opcode op = c == 'J' || c == 'D' ? Opcode.MOVE_WIDE_16 : c == 'L' || c == '[' ? Opcode.MOVE_OBJECT_16 : Opcode.MOVE_16;
		return new BuilderInstruction32x(op, dest, src);
	}

	private static BuilderInstruction moveResult(String type, int register) {
		char c = type.charAt(0);
		Opcode op = c == 'J' || c == 'D' ? Opcode.MOVE_RESULT_WIDE : c == 'L' || c == '[' ? Opcode.MOVE_RESULT_OBJECT : Opcode.MOVE_RESULT;
		return new BuilderInstruction11x(op, register);
	}
}
