package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction30t;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction31i;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction51l;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import ytloom.runtime.LoomPatchException;
import ytloom.runtime.data.OptionEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Sets option fields at the end of their class's static initializer, after its own field initializers (the defaults):
 *
 * <pre>
 * ...original code, each return-void replaced by goto/32 :options
 * :options
 * const-string v(n), "value"          (const / const-wide by type; const/4 0 for null)
 * sput-object v(n), Owner;->field:Ljava/lang/String;
 * return-void
 * </pre>
 *
 * Without a static initializer (d8 may turn constant initializers into static values and drop it), one is created.
 * A static initializer has no parameters, so the two added registers on top are free.
 */
public final class OptionWriter {
	private static final int EXTRA = 2;

	private OptionWriter() {
	}

	/** @param values field → value, in the order to assign */
	public static Method clinit(ClassDef owner, Map<OptionEntry, Object> values) {
		Method old = null;
		for (Method m : owner.getMethods()) {
			if (m.getName().equals("<clinit>")) old = m;
		}
		MethodImplementation code = old == null ? null : old.getImplementation();
		int base = code == null ? 0 : code.getRegisterCount();
		if (base + EXTRA > 256) {
			throw new LoomPatchException("The static initializer of " + owner.getType() + " uses too many registers to set options");
		}
		List<Instruction> instructions = new ArrayList<>();
		if (code != null) code.getInstructions().forEach(instructions::add);
		MutableMethodImplementation impl = new MutableMethodImplementation(new ImmutableMethodImplementation(base + EXTRA,
				instructions, code == null ? null : code.getTryBlocks(), code == null ? null : code.getDebugItems()));

		int tail = impl.getInstructions().size();
		values.forEach((option, value) -> assign(impl, owner.getType(), option, value, base));
		impl.addInstruction(new BuilderInstruction10x(Opcode.RETURN_VOID));
		Label options = impl.newLabelForIndex(tail);
		for (int i = 0; i < tail; i++) {
			if (impl.getInstructions().get(i).getOpcode() == Opcode.RETURN_VOID) {
				impl.replaceInstruction(i, new BuilderInstruction30t(Opcode.GOTO_32, options));
			}
		}
		int flags = AccessFlags.STATIC.getValue() | AccessFlags.CONSTRUCTOR.getValue();
		return new ImmutableMethod(owner.getType(), "<clinit>", null, "V", old == null ? flags : old.getAccessFlags(),
				null, null, impl);
	}

	private static void assign(MutableMethodImplementation impl, String ownerType, OptionEntry option, Object value, int reg) {
		ImmutableFieldReference field = new ImmutableFieldReference(ownerType, option.field(), option.type());
		List<BuilderInstruction> code = new ArrayList<>();
		switch (option.type()) {
			case OptionEntry.STRING:
				code.add(value == null ? new BuilderInstruction31i(Opcode.CONST, reg, 0)
						: new BuilderInstruction21c(Opcode.CONST_STRING, reg, new ImmutableStringReference((String) value)));
				code.add(new BuilderInstruction21c(Opcode.SPUT_OBJECT, reg, field));
				break;
			case OptionEntry.BOOLEAN:
				code.add(new BuilderInstruction31i(Opcode.CONST, reg, (Boolean) value ? 1 : 0));
				code.add(new BuilderInstruction21c(Opcode.SPUT_BOOLEAN, reg, field));
				break;
			case OptionEntry.INT:
				code.add(new BuilderInstruction31i(Opcode.CONST, reg, (Integer) value));
				code.add(new BuilderInstruction21c(Opcode.SPUT, reg, field));
				break;
			case OptionEntry.LONG:
				code.add(new BuilderInstruction51l(Opcode.CONST_WIDE, reg, (Long) value));
				code.add(new BuilderInstruction21c(Opcode.SPUT_WIDE, reg, field));
				break;
			default:
				throw new IllegalArgumentException("Option type " + option.type());
		}
		code.forEach(impl::addInstruction);
	}
}
