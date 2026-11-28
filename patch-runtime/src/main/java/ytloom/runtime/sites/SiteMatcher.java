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
		List<Instruction> insns = new ArrayList<>();
		code.getInstructions().forEach(insns::add);
		return match(insns, fromIndex, at);
	}

	static List<Integer> match(List<Instruction> insns, int fromIndex, AtEntry at) {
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
			if (at.point() == AtEntry.Point.TAIL && !found.isEmpty()) found = List.of(found.get(found.size() - 1));
		}
		if (at.ordinal() < 0) return found;
		return at.ordinal() < found.size() ? List.of(found.get(at.ordinal())) : List.of();
	}

	private static boolean matches(List<Instruction> insns, int lo, int i, AtEntry at, Literal literal) {
		Instruction insn = insns.get(i);
		Opcode op = insn.getOpcode();
		switch (at.point()) {
			case RETURN:
			case TAIL:
				boolean isReturn = op == Opcode.RETURN_VOID || op == Opcode.RETURN || op == Opcode.RETURN_WIDE || op == Opcode.RETURN_OBJECT;
				return isReturn && !endsCancelPath(insns, i);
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

	/** Whether the return at {@code i} is the early return a cancellable yt-loom inject added: it follows a callback call. */
	private static boolean endsCancelPath(List<Instruction> insns, int i) {
		for (int j = Math.max(0, i - 3); j < i; j++) {
			Instruction insn = insns.get(j);
			if (!(insn instanceof ReferenceInstruction) || !(((ReferenceInstruction) insn).getReference() instanceof MethodReference)) continue;
			String owner = ((MethodReference) ((ReferenceInstruction) insn).getReference()).getDefiningClass();
			if (owner.endsWith("/api/CallbackInfo;") || owner.endsWith("/api/CallbackInfoReturnable;")) return true;
		}
		return false;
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

	static int[] registers(Instruction insn) {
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
