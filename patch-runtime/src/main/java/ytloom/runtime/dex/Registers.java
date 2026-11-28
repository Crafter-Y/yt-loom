package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.Format;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction12x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21ih;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21lh;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21s;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22b;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22s;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22t;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction23x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction31c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction31i;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction31t;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction32x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction45cc;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction4rcc;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction51l;
import com.android.tools.smali.dexlib2.iface.instruction.DualReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.reference.Reference;

import java.util.function.IntUnaryOperator;

/** Rewrites the register numbers of one instruction. */
final class Registers {
	private Registers() {
	}

	/** The instruction with every register mapped, or the same instance when no register changes. */
	static BuilderInstruction map(BuilderInstruction insn, IntUnaryOperator f) {
		Opcode op = insn.getOpcode();
		switch (op.format) {
			case Format11n: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction11n(op, f.applyAsInt(a), lit(insn));
			}
			case Format11x: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction11x(op, f.applyAsInt(a));
			}
			case Format12x: {
				int a = a(insn), b = b(insn);
				return same(f, a, b) ? insn : new BuilderInstruction12x(op, f.applyAsInt(a), f.applyAsInt(b));
			}
			case Format21c: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction21c(op, f.applyAsInt(a), ref(insn));
			}
			case Format21ih: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction21ih(op, f.applyAsInt(a), lit(insn));
			}
			case Format21lh: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction21lh(op, f.applyAsInt(a), wide(insn));
			}
			case Format21s: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction21s(op, f.applyAsInt(a), lit(insn));
			}
			case Format21t: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction21t(op, f.applyAsInt(a), target(insn));
			}
			case Format22b: {
				int a = a(insn), b = b(insn);
				return same(f, a, b) ? insn : new BuilderInstruction22b(op, f.applyAsInt(a), f.applyAsInt(b), lit(insn));
			}
			case Format22c: {
				int a = a(insn), b = b(insn);
				return same(f, a, b) ? insn : new BuilderInstruction22c(op, f.applyAsInt(a), f.applyAsInt(b), ref(insn));
			}
			case Format22s: {
				int a = a(insn), b = b(insn);
				return same(f, a, b) ? insn : new BuilderInstruction22s(op, f.applyAsInt(a), f.applyAsInt(b), lit(insn));
			}
			case Format22t: {
				int a = a(insn), b = b(insn);
				return same(f, a, b) ? insn : new BuilderInstruction22t(op, f.applyAsInt(a), f.applyAsInt(b), target(insn));
			}
			case Format22x: {
				int a = a(insn), b = b(insn);
				return same(f, a, b) ? insn : new BuilderInstruction22x(op, f.applyAsInt(a), f.applyAsInt(b));
			}
			case Format23x: {
				int a = a(insn), b = b(insn), c = ((ThreeRegisterInstruction) insn).getRegisterC();
				return same(f, a, b) && f.applyAsInt(c) == c ? insn
						: new BuilderInstruction23x(op, f.applyAsInt(a), f.applyAsInt(b), f.applyAsInt(c));
			}
			case Format31c: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction31c(op, f.applyAsInt(a), ref(insn));
			}
			case Format31i: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction31i(op, f.applyAsInt(a), lit(insn));
			}
			case Format31t: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction31t(op, f.applyAsInt(a), target(insn));
			}
			case Format32x: {
				int a = a(insn), b = b(insn);
				return same(f, a, b) ? insn : new BuilderInstruction32x(op, f.applyAsInt(a), f.applyAsInt(b));
			}
			case Format35c:
			case Format45cc: {
				FiveRegisterInstruction five = (FiveRegisterInstruction) insn;
				int[] r = {five.getRegisterC(), five.getRegisterD(), five.getRegisterE(), five.getRegisterF(), five.getRegisterG()};
				int n = five.getRegisterCount();
				boolean changed = false;
				for (int i = 0; i < n; i++) {
					int m = f.applyAsInt(r[i]);
					changed |= m != r[i];
					r[i] = m;
				}
				if (!changed) return insn;
				return op.format == Format.Format35c
						? new BuilderInstruction35c(op, n, r[0], r[1], r[2], r[3], r[4], ref(insn))
						: new BuilderInstruction45cc(op, n, r[0], r[1], r[2], r[3], r[4], ref(insn), ref2(insn));
			}
			case Format3rc:
			case Format4rcc: {
				RegisterRangeInstruction range = (RegisterRangeInstruction) insn;
				int start = range.getStartRegister();
				int n = range.getRegisterCount();
				int m = f.applyAsInt(start);
				if (m == start) return insn;
				for (int i = 1; i < n; i++) {
					if (f.applyAsInt(start + i) != m + i) throw new IllegalStateException("a register range would split: " + op);
				}
				return op.format == Format.Format3rc
						? new BuilderInstruction3rc(op, m, n, ref(insn))
						: new BuilderInstruction4rcc(op, m, n, ref(insn), ref2(insn));
			}
			case Format51l: {
				int a = a(insn);
				return f.applyAsInt(a) == a ? insn : new BuilderInstruction51l(op, f.applyAsInt(a), wide(insn));
			}
			default:
				return insn;
		}
	}

	private static boolean same(IntUnaryOperator f, int a, int b) {
		return f.applyAsInt(a) == a && f.applyAsInt(b) == b;
	}

	private static int a(BuilderInstruction insn) {
		return ((OneRegisterInstruction) insn).getRegisterA();
	}

	private static int b(BuilderInstruction insn) {
		return ((TwoRegisterInstruction) insn).getRegisterB();
	}

	private static int lit(BuilderInstruction insn) {
		return ((NarrowLiteralInstruction) insn).getNarrowLiteral();
	}

	private static long wide(BuilderInstruction insn) {
		return ((WideLiteralInstruction) insn).getWideLiteral();
	}

	private static Reference ref(BuilderInstruction insn) {
		return ((ReferenceInstruction) insn).getReference();
	}

	private static Reference ref2(BuilderInstruction insn) {
		return ((DualReferenceInstruction) insn).getReference2();
	}

	private static Label target(BuilderInstruction insn) {
		return ((BuilderOffsetInstruction) insn).getTarget();
	}
}
