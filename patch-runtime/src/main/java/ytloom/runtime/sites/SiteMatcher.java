package ytloom.runtime.sites;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.iface.reference.TypeReference;

import java.util.ArrayList;
import java.util.List;

/** Finds the instructions an {@link AtEntry} selects; the same code runs at build time and at patch time. */
public final class SiteMatcher {
	private SiteMatcher() {
	}

	/** Indices of the matching instructions at or after {@code fromIndex}, in order. */
	public static List<Integer> match(MethodImplementation code, int fromIndex, AtEntry at) {
		return select(candidates(code, fromIndex, at), at);
	}

	/** Every site {@code at} matches before TAIL and the ordinal pick one; the count patch time compares with the build. */
	public static List<Integer> candidates(MethodImplementation code, int fromIndex, AtEntry at) {
		List<Instruction> insns = new ArrayList<>();
		code.getInstructions().forEach(insns::add);
		return candidates(insns, fromIndex, at);
	}

	/** The sites of {@code candidates} that TAIL and the ordinal select. */
	public static List<Integer> select(List<Integer> candidates, AtEntry at) {
		List<Integer> found = at.point() == AtEntry.Point.TAIL && !candidates.isEmpty() ? List.of(candidates.get(candidates.size() - 1)) : candidates;
		if (at.ordinal() < 0) return found;
		return at.ordinal() < found.size() ? List.of(found.get(at.ordinal())) : List.of();
	}

	static List<Integer> match(List<Instruction> insns, int fromIndex, AtEntry at) {
		return select(candidates(insns, fromIndex, at), at);
	}

	private static List<Integer> candidates(List<Instruction> insns, int fromIndex, AtEntry at) {
		int lo = fromIndex;
		int hi = insns.size();
		if (at.sliceFrom() != null && at.sliceFrom().point() != AtEntry.Point.HEAD) {
			List<Integer> from = match(insns, fromIndex, at.sliceFrom());
			if (from.isEmpty()) return List.of();
			lo = from.get(0) + 1;
		}
		if (at.sliceTo() != null && at.sliceTo().point() != AtEntry.Point.TAIL) {
			List<Integer> to = match(insns, fromIndex, at.sliceTo());
			if (to.isEmpty()) return List.of();
			hi = to.get(0);
		}
		List<Integer> found = new ArrayList<>();
		if (at.point() == AtEntry.Point.HEAD) {
			found.add(lo);
		} else {
			Literal literal = at.constant() == null ? null : Literal.parse(at.constant());
			for (int i = lo; i < hi; i++) {
				if (matches(insns, lo, i, at, literal)) found.add(i);
			}
		}
		return found;
	}

	private static boolean matches(List<Instruction> insns, int lo, int i, AtEntry at, Literal literal) {
		Instruction insn = insns.get(i);
		Opcode op = insn.getOpcode();
		switch (at.point()) {
			case RETURN:
			case TAIL:
				return isReturn(op) && !endsCancelPath(insns, i);
			case INVOKE:
				if (!isInvoke(op) || !describe((MethodReference) ((ReferenceInstruction) insn).getReference()).equals(at.target())) return false;
				return literal == null || hasConstantArgument(insns, lo, i, literal);
			case FIELD:
				if (!isFieldAccess(op) || !describe((FieldReference) ((ReferenceInstruction) insn).getReference()).equals(at.target())) return false;
				return at.opcode() == 0 || fieldOpcode(op) == at.opcode();
			case NEW:
				return op == Opcode.NEW_INSTANCE && ((TypeReference) ((ReferenceInstruction) insn).getReference()).getType().equals(at.target());
			case CONSTANT:
				return literal != null && isConstant(insn, literal);
			default:
				return false;
		}
	}

	/** The {@code <init>} call that initialises the object a {@code new-instance} made, or -1 if a copy of it is used first. */
	public static int constructorCall(List<? extends Instruction> insns, int newIndex) {
		int register = ((OneRegisterInstruction) insns.get(newIndex)).getRegisterA();
		for (int i = newIndex + 1; i < insns.size(); i++) {
			Instruction insn = insns.get(i);
			Opcode op = insn.getOpcode();
			if ((op == Opcode.INVOKE_DIRECT || op == Opcode.INVOKE_DIRECT_RANGE) && registers(insn)[0] == register
					&& ((MethodReference) ((ReferenceInstruction) insn).getReference()).getName().equals("<init>")) return i;
			if (op.name().startsWith("MOVE_OBJECT") && insn instanceof TwoRegisterInstruction
					&& ((TwoRegisterInstruction) insn).getRegisterB() == register) return -1;
			if (writes(insn, register)) return -1;
		}
		return -1;
	}

	/** Whether the return at {@code i} ends a cancel path yt-loom added: only its move-result, check-cast or if-eqz lead back to a callback call. */
	private static boolean endsCancelPath(List<Instruction> insns, int i) {
		for (int j = i - 1; j >= 0; j--) {
			Instruction insn = insns.get(j);
			Opcode op = insn.getOpcode();
			if (op.name().startsWith("MOVE_RESULT") || op == Opcode.CHECK_CAST || op == Opcode.IF_EQZ) continue;
			if (!(insn instanceof ReferenceInstruction) || !(((ReferenceInstruction) insn).getReference() instanceof MethodReference)) return false;
			return isCallbackType(((MethodReference) ((ReferenceInstruction) insn).getReference()).getDefiningClass());
		}
		return false;
	}

	public static boolean isReturn(Opcode op) {
		return op == Opcode.RETURN_VOID || op == Opcode.RETURN || op == Opcode.RETURN_WIDE || op == Opcode.RETURN_OBJECT;
	}

	/** Whether {@code type} is yt-loom's callback type of any bundle; relocation keeps it under {@code <pkg>/api/}. */
	public static boolean isCallbackType(String type) {
		return type.endsWith("/api/CallbackInfo;") || type.endsWith("/api/CallbackInfoReturnable;");
	}

	static boolean isInvoke(Opcode op) {
		String n = op.name();
		return n.startsWith("INVOKE_") && !n.startsWith("INVOKE_CUSTOM") && !n.startsWith("INVOKE_POLYMORPHIC");
	}

	static boolean isFieldAccess(Opcode op) {
		String n = op.name();
		return n.startsWith("IGET") || n.startsWith("IPUT") || n.startsWith("SGET") || n.startsWith("SPUT");
	}

	private static int fieldOpcode(Opcode op) {
		String n = op.name();
		return n.startsWith("IGET") ? AtEntry.GETFIELD : n.startsWith("IPUT") ? AtEntry.PUTFIELD
				: n.startsWith("SGET") ? AtEntry.GETSTATIC : AtEntry.PUTSTATIC;
	}

	/** Whether one of the call's argument registers was last set by {@code literal}, looking back to {@code lo}. */
	private static boolean hasConstantArgument(List<Instruction> insns, int lo, int call, Literal literal) {
		for (int register : registers(insns.get(call))) {
			for (int j = call - 1; j >= lo; j--) {
				Instruction def = insns.get(j);
				if (!writes(def, register)) continue;
				if (isConstant(def, literal) && ((OneRegisterInstruction) def).getRegisterA() == register) return true;
				break;
			}
		}
		return false;
	}

	private static boolean writes(Instruction insn, int register) {
		if (!insn.getOpcode().setsRegister() || !(insn instanceof OneRegisterInstruction)) return false;
		int a = ((OneRegisterInstruction) insn).getRegisterA();
		return a == register || (insn.getOpcode().setsWideRegister() && a + 1 == register);
	}

	static boolean isConstant(Instruction insn, Literal literal) {
		Opcode op = insn.getOpcode();
		if (op == Opcode.CONST_STRING || op == Opcode.CONST_STRING_JUMBO) {
			return literal.type() == 'S' && ((StringReference) ((ReferenceInstruction) insn).getReference()).getString().equals(literal.text());
		}
		if (literal.type() == 'S') return false;
		if (op.name().startsWith("CONST_WIDE")) return literal.isWide() && ((WideLiteralInstruction) insn).getWideLiteral() == literal.bits();
		if (op == Opcode.CONST_4 || op == Opcode.CONST_16 || op == Opcode.CONST || op == Opcode.CONST_HIGH16) {
			return !literal.isWide() && ((NarrowLiteralInstruction) insn).getNarrowLiteral() == (int) literal.bits();
		}
		return false;
	}

	public static int[] registers(Instruction insn) {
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

	public static String describe(MethodReference m) {
		return m.getDefiningClass() + "->" + m.getName() + "(" + String.join("", m.getParameterTypes()) + ")" + m.getReturnType();
	}

	public static String describe(FieldReference f) {
		return f.getDefiningClass() + "->" + f.getName() + ":" + f.getType();
	}
}
