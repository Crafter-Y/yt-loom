package ytloom.build.sites;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Proves the type of a numeric constant from the first instruction that reads it; dex constants carry no type. */
public final class ConstantUse {
	/** Read, but the reader accepts several types (int or float, int or reference, …). */
	private static final char AMBIGUOUS = '?';

	private ConstantUse() {
	}

	/** {@code I}, {@code J}, {@code F}, {@code D}, {@code Z}, {@code B}, {@code S}, {@code C} or {@code L}; empty when not provable. */
	public static Optional<Character> provenType(Method method, int constIndex) {
		List<Instruction> insns = new ArrayList<>();
		method.getImplementation().getInstructions().forEach(insns::add);
		int register = ((OneRegisterInstruction) insns.get(constIndex)).getRegisterA();
		boolean wide = insns.get(constIndex).getOpcode().setsWideRegister();
		for (int i = constIndex + 1; i < insns.size(); i++) {
			Instruction insn = insns.get(i);
			Character type = readType(method, insn, register);
			if (type != null) return type == AMBIGUOUS ? Optional.empty() : Optional.of(type);
			if (writes(insn, register, wide) || endsStraightLine(insn.getOpcode())) return Optional.empty();
		}
		return Optional.empty();
	}

	/** The type {@code insn} reads {@code register} as, {@link #AMBIGUOUS}, or null when it does not read it. */
	private static Character readType(Method method, Instruction insn, int register) {
		Opcode op = insn.getOpcode();
		String n = op.name();
		if (n.startsWith("INVOKE_")) return invokeArgument(insn, register);
		if (n.startsWith("RETURN") && op != Opcode.RETURN_VOID) {
			return a(insn) == register ? normalize(method.getReturnType().charAt(0)) : null;
		}
		if (n.startsWith("IPUT") || n.startsWith("SPUT")) {
			if (a(insn) == register) return normalize(((FieldReference) ((ReferenceInstruction) insn).getReference()).getType().charAt(0));
			return n.startsWith("IPUT") && b(insn) == register ? 'L' : null;
		}
		if (n.startsWith("IGET")) return b(insn) == register ? 'L' : null;
		if (n.startsWith("AGET") || n.startsWith("APUT")) {
			if (b(insn) == register) return 'L';
			if (((ThreeRegisterInstruction) insn).getRegisterC() == register) return 'I';
			if (n.startsWith("APUT") && a(insn) == register) return arrayElement(n);
			return null;
		}
		if (n.startsWith("IF_")) {
			boolean reads = a(insn) == register || (insn instanceof TwoRegisterInstruction && b(insn) == register);
			if (!reads) return null;
			return n.equals("IF_EQ") || n.equals("IF_NE") || n.equals("IF_EQZ") || n.equals("IF_NEZ") ? AMBIGUOUS : 'I';
		}
		if (op == Opcode.PACKED_SWITCH || op == Opcode.SPARSE_SWITCH) return a(insn) == register ? 'I' : null;
		if (op == Opcode.NEW_ARRAY) return b(insn) == register ? 'I' : null;
		if (op == Opcode.ARRAY_LENGTH || op == Opcode.INSTANCE_OF) return b(insn) == register ? 'L' : null;
		if (op == Opcode.CHECK_CAST || op == Opcode.MONITOR_ENTER || op == Opcode.MONITOR_EXIT || op == Opcode.THROW
				|| op == Opcode.FILL_ARRAY_DATA) {
			return a(insn) == register ? 'L' : null;
		}
		if (n.startsWith("MOVE_OBJECT")) return b(insn) == register ? 'L' : null;
		Character arithmetic = arithmetic(insn, n, register);
		if (arithmetic != null) return arithmetic;
		return readsAny(insn, register) ? AMBIGUOUS : null;
	}

	private static Character invokeArgument(Instruction insn, int register) {
		MethodReference ref = (MethodReference) ((ReferenceInstruction) insn).getReference();
		List<Character> slots = new ArrayList<>();
		if (!insn.getOpcode().name().startsWith("INVOKE_STATIC")) slots.add('L');
		for (CharSequence p : ref.getParameterTypes()) {
			char c = normalize(p.charAt(0));
			slots.add(c);
			if (c == 'J' || c == 'D') slots.add(c);
		}
		int[] registers = registers(insn);
		for (int i = 0; i < registers.length && i < slots.size(); i++) {
			if (registers[i] == register) return slots.get(i);
		}
		return null;
	}

	/** Typed arithmetic, comparisons and conversions name their operand type: {@code ADD_INT}, {@code CMPL_FLOAT}, {@code LONG_TO_INT}. */
	private static Character arithmetic(Instruction insn, String n, int register) {
		Character type = n.startsWith("INT_TO") ? Character.valueOf('I') : n.startsWith("LONG_TO") ? Character.valueOf('J')
				: n.startsWith("FLOAT_TO") ? Character.valueOf('F') : n.startsWith("DOUBLE_TO") ? Character.valueOf('D')
				: n.contains("_INT") ? Character.valueOf('I') : n.contains("_LONG") ? Character.valueOf('J')
				: n.contains("_FLOAT") ? Character.valueOf('F') : n.contains("_DOUBLE") ? Character.valueOf('D') : null;
		if (type == null || n.startsWith("CONST") || n.startsWith("MOVE")) return null;
		boolean shift = n.startsWith("SHL") || n.startsWith("SHR") || n.startsWith("USHR");
		if (insn instanceof ThreeRegisterInstruction three) {
			if (three.getRegisterB() == register) return type;
			if (three.getRegisterC() == register) return shift ? 'I' : type;
			return null;
		}
		if (n.endsWith("_2ADDR")) {
			if (a(insn) == register) return type;
			if (b(insn) == register) return shift ? 'I' : type;
			return null;
		}
		if (insn instanceof TwoRegisterInstruction) return b(insn) == register ? type : null;
		return null;
	}

	private static char arrayElement(String n) {
		return switch (n) {
			case "APUT_OBJECT" -> 'L';
			case "APUT_BOOLEAN" -> 'Z';
			case "APUT_BYTE" -> 'B';
			case "APUT_CHAR" -> 'C';
			case "APUT_SHORT" -> 'S';
			default -> AMBIGUOUS;
		};
	}

	private static boolean readsAny(Instruction insn, int register) {
		if (insn instanceof FiveRegisterInstruction || insn instanceof RegisterRangeInstruction) {
			for (int r : registers(insn)) if (r == register) return true;
			return false;
		}
		if (insn instanceof ThreeRegisterInstruction three && (three.getRegisterB() == register || three.getRegisterC() == register)) return true;
		if (insn instanceof TwoRegisterInstruction two && two.getRegisterB() == register) return true;
		return insn instanceof OneRegisterInstruction one && !insn.getOpcode().setsRegister() && one.getRegisterA() == register;
	}

	private static boolean writes(Instruction insn, int register, boolean wide) {
		if (!insn.getOpcode().setsRegister() || !(insn instanceof OneRegisterInstruction one)) return false;
		int a = one.getRegisterA();
		return a == register || (insn.getOpcode().setsWideRegister() && a + 1 == register) || (wide && a == register + 1);
	}

	private static boolean endsStraightLine(Opcode op) {
		String n = op.name();
		return n.startsWith("GOTO") || n.startsWith("IF_") || n.startsWith("RETURN") || op == Opcode.THROW
				|| op == Opcode.PACKED_SWITCH || op == Opcode.SPARSE_SWITCH;
	}

	private static int[] registers(Instruction insn) {
		if (insn instanceof RegisterRangeInstruction range) {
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

	private static int a(Instruction insn) {
		return ((OneRegisterInstruction) insn).getRegisterA();
	}

	private static int b(Instruction insn) {
		return ((TwoRegisterInstruction) insn).getRegisterB();
	}

	private static char normalize(char c) {
		return c == '[' ? 'L' : c;
	}
}
