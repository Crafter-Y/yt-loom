package ytloom.build.resolve;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction12x;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction32x;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction3rc;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SiteResolverTest {
	static final ImmutableMethodReference SUPER = new ImmutableMethodReference("Ljava/lang/Object;", "<init>", List.of(), "V");
	static final ImmutableMethodReference OTHER = new ImmutableMethodReference("Lb;", "<init>", List.of(), "V");

	@Test
	void superCallOnThisRegister() {
		List<Instruction> insns = List.of(new ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 1, 1, 0, 0, 0, 0, SUPER),
				new ImmutableInstruction10x(Opcode.RETURN_VOID));
		assertEquals(0, SiteResolver.superCall(insns, 1));
	}

	@Test
	void superCallOnACopyOfThis() {
		List<Instruction> insns = List.of(new ImmutableInstruction32x(Opcode.MOVE_OBJECT_16, 0, 1),
				new ImmutableInstruction3rc(Opcode.INVOKE_DIRECT_RANGE, 0, 1, SUPER), new ImmutableInstruction10x(Opcode.RETURN_VOID));
		assertEquals(1, SiteResolver.superCall(insns, 1));
	}

	@Test
	void constructionOfAnotherObjectIsNotTheSuperCall() {
		List<Instruction> insns = List.of(new ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 1, 0, 0, 0, 0, 0, OTHER),
				new ImmutableInstruction12x(Opcode.MOVE_OBJECT, 0, 1), new ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 1, 0, 0, 0, 0, 0, SUPER),
				new ImmutableInstruction10x(Opcode.RETURN_VOID));
		assertEquals(2, SiteResolver.superCall(insns, 1));
	}
}
