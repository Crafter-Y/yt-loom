package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21s;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction32x;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction32x;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;
import ytloom.runtime.LoomPatchException;

import java.util.ArrayList;
import java.util.List;

/** A method opened for editing: {@code [body][scratch][preserved parameters]}, the body working on parameter copies. */
public final class MethodFrame {
	/** Ends the frame header {@code [head blocks][parameter copies][const/16 <first scratch>, MARKER]}. */
	public static final int MARKER = 0x4c4d;

	private final Method method;
	private final int params;
	private final List<HeadBlock> blocks = new ArrayList<>();
	private MutableMethodImplementation code;
	/** First scratch register (= body register count), or -1 without a frame. */
	private int body = -1;

	private MethodFrame(Method method) {
		this.method = method;
		this.params = parameterRegisters(method);
	}

	public static MethodFrame open(Method method) {
		MethodFrame f = new MethodFrame(method);
		List<Instruction> instructions = new ArrayList<>();
		method.getImplementation().getInstructions().forEach(instructions::add);
		int stripped = HeadBlock.parse(instructions, f.blocks);
		f.code = new MutableMethodImplementation(method.getImplementation());
		for (int i = 0; i < stripped; i++) f.code.removeInstruction(0);
		f.body = f.detect();
		return f;
	}

	public MutableMethodImplementation code() {
		return code;
	}

	/** Index of the first instruction after the frame header. */
	public int bodyStart() {
		return body < 0 ? 0 : copyCount() + 1;
	}

	public int paramStart() {
		return code.getRegisterCount() - params;
	}

	/** Creates or grows the frame; returns the first of {@code registers} scratch registers right below the parameters. */
	public int scratchBelowParams(int registers) {
		if (body < 0) create(Math.max(registers, 1));
		else if (scratch() < registers) grow(registers - scratch());
		return paramStart() - registers;
	}

	String returnType() {
		return method.getReturnType();
	}

	String describe() {
		return method.getDefiningClass() + "->" + method.getName();
	}

	void addHeadBlock(HeadBlock block) {
		blocks.add(block);
	}

	public Method finish() {
		int required = 0;
		for (HeadBlock b : blocks) required = Math.max(required, b.required(method.getReturnType()));
		int free = code.getRegisterCount() - params;
		if (free < required) {
			if (body < 0) create(Math.max(1, required - code.getRegisterCount()));
			else grow(required - free);
		}
		for (int i = blocks.size() - 1; i >= 0; i--) blocks.get(i).insert(code, params, method.getReturnType());
		return new ImmutableMethod(method.getDefiningClass(), method.getName(), method.getParameters(), method.getReturnType(),
				method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(), code);
	}

	private int scratch() {
		return code.getRegisterCount() - params - body;
	}

	/** One copy per parameter, plus {@code this}. */
	private int copyCount() {
		return (isStatic(method) ? 0 : 1) + method.getParameterTypes().size();
	}

	/** The first scratch register of an existing frame at index 0, or -1. */
	private int detect() {
		int copies = copyCount();
		List<BuilderInstruction> insns = code.getInstructions();
		if (insns.size() <= copies) return -1;
		Instruction marker = insns.get(copies);
		if (marker.getOpcode() != Opcode.CONST_16 || ((NarrowLiteralInstruction) marker).getNarrowLiteral() != MARKER) return -1;
		int first = ((OneRegisterInstruction) marker).getRegisterA();
		int delta = code.getRegisterCount() - first;
		int dest = first - params;
		if (delta <= params || dest < 0) return -1;
		for (int i = 0; i < copies; i++) {
			Instruction insn = insns.get(i);
			if (!(insn instanceof Instruction32x)) return -1;
			Instruction32x move = (Instruction32x) insn;
			if (move.getRegisterA() != dest || move.getRegisterB() - move.getRegisterA() != delta) return -1;
			dest += insn.getOpcode() == Opcode.MOVE_WIDE_16 ? 2 : 1;
		}
		return first;
	}

	private void create(int scratch) {
		int old = code.getRegisterCount();
		if (old > 255) throw new LoomPatchException(describe() + " has too many registers to edit");
		resize(old + scratch + params);
		body = old;
		List<BuilderInstruction> header = new ArrayList<>();
		int dest = old - params;
		int src = body + scratch;
		if (!isStatic(method)) header.add(new BuilderInstruction32x(Opcode.MOVE_OBJECT_16, dest++, src++));
		for (CharSequence type : method.getParameterTypes()) {
			char c = type.charAt(0);
			Opcode op = c == 'J' || c == 'D' ? Opcode.MOVE_WIDE_16 : c == 'L' || c == '[' ? Opcode.MOVE_OBJECT_16 : Opcode.MOVE_16;
			header.add(new BuilderInstruction32x(op, dest, src));
			int width = op == Opcode.MOVE_WIDE_16 ? 2 : 1;
			dest += width;
			src += width;
		}
		header.add(new BuilderInstruction21s(Opcode.CONST_16, body, MARKER));
		for (int i = 0; i < header.size(); i++) code.addInstruction(i, header.get(i));
	}

	/** Adds {@code by} scratch registers; everything from the scratch up moves, the marker stays. */
	private void grow(int by) {
		int markerIndex = copyCount();
		List<BuilderInstruction> insns = code.getInstructions();
		for (int i = 0; i < insns.size(); i++) {
			if (i == markerIndex) continue;
			BuilderInstruction insn = insns.get(i);
			BuilderInstruction mapped = Registers.map(insn, r -> r >= body ? r + by : r);
			if (mapped != insn) code.replaceInstruction(i, mapped);
		}
		resize(code.getRegisterCount() + by);
	}

	private void resize(int registers) {
		code = new MutableMethodImplementation(new ImmutableMethodImplementation(registers, code.getInstructions(),
				code.getTryBlocks(), code.getDebugItems()));
	}

	static boolean isStatic(Method method) {
		return (method.getAccessFlags() & 0x0008) != 0;
	}

	/** Registers the parameters take, including {@code this}. */
	static int parameterRegisters(Method method) {
		int count = isStatic(method) ? 0 : 1;
		for (CharSequence type : method.getParameterTypes()) count += SiteEdits.width(type.toString());
		return count;
	}
}
