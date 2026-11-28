package ytloom.build.sites;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import org.junit.jupiter.api.Test;
import ytloom.testing.FixtureDex;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConstantUseTest {
	static final Map<String, Method> METHODS = FixtureDex.methods("t.C", "package t;\n"
			+ "public class C {\n"
			+ "\tstatic void takeInt(int x) {}\n"
			+ "\tstatic void takeObj(Object o) {}\n"
			+ "\tpublic void zeroAsInt() { takeInt(0); }\n"
			+ "\tpublic void zeroAsObject() { takeObj(null); }\n"
			+ "\tpublic float floatBits(float f) { return f + 1.5f; }\n"
			+ "\tpublic void onlyCompared(int x) { int y = 3; if (y == x) takeInt(x); }\n"
			+ "\tpublic long wide() { long x = 7L; return x; }\n"
			+ "}\n");

	/** The type ConstantUse proves for the first constant instruction of {@code method}. */
	static Optional<Character> firstConstant(String method) {
		Method m = METHODS.get(method);
		List<Instruction> insns = new ArrayList<>();
		m.getImplementation().getInstructions().forEach(insns::add);
		for (int i = 0; i < insns.size(); i++) {
			Opcode op = insns.get(i).getOpcode();
			if (op.name().startsWith("CONST") && !op.name().startsWith("CONST_STRING") && op != Opcode.CONST_CLASS) {
				return ConstantUse.provenType(m, i);
			}
		}
		throw new AssertionError("no constant in " + method);
	}

	@Test
	void zeroPassedAsIntIsInt() {
		assertEquals(Optional.of('I'), firstConstant("zeroAsInt"));
	}

	@Test
	void zeroPassedAsObjectIsReference() {
		assertEquals(Optional.of('L'), firstConstant("zeroAsObject"));
	}

	@Test
	void floatBitsUsedByFloatAdditionAreFloat() {
		assertEquals(Optional.of('F'), firstConstant("floatBits"));
	}

	@Test
	void constantOnlyComparedForEqualityIsUnproven() {
		assertEquals(Optional.empty(), firstConstant("onlyCompared"));
	}

	@Test
	void wideConstantReturnedAsLongIsLong() {
		assertEquals(Optional.of('J'), firstConstant("wide"));
	}
}
