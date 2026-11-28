package ytloom.runtime.sites;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.TypeReference;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction12x;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;
import org.junit.jupiter.api.Test;
import ytloom.runtime.sites.AtEntry.Point;
import ytloom.runtime.sites.AtEntry.Shift;
import ytloom.testing.FixtureDex;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SiteMatcherTest {
	static final Map<String, Method> METHODS = FixtureDex.methods("t.S", "package t;\n"
			+ "public class S {\n"
			+ "\tstatic int a() { return 1; }\n"
			+ "\tstatic int b() { return 2; }\n"
			+ "\tstatic void take(String s) {}\n"
			+ "\tstatic boolean flag(long id, boolean def) { return def; }\n"
			+ "\tint f;\n"
			+ "\tpublic int calls() { int x = a(); int y = a(); int z = a(); return x + y + z; }\n"
			+ "\tpublic boolean flags() { boolean p = flag(111L, false); boolean q = flag(222L, false); return p && q; }\n"
			+ "\tpublic void fields() { int v = f; f = v + 1; }\n"
			+ "\tpublic Object news() { return new StringBuilder(); }\n"
			+ "\tpublic float consts() { take(\"x\"); return 1.5f; }\n"
			+ "\tpublic int sliced() { a(); b(); a(); return a(); }\n"
			+ "\tpublic int returns(boolean c) { if (c) return 1; return 2; }\n"
			+ "}\n");

	static AtEntry at(Point point, String target) {
		return new AtEntry(point, target, 0, null, -1, Shift.BEFORE, null, null);
	}

	static List<Integer> match(String method, AtEntry at) {
		return SiteMatcher.match(METHODS.get(method).getImplementation(), 0, at);
	}

	static Opcode opcode(String method, int index) {
		MethodImplementation impl = METHODS.get(method).getImplementation();
		List<Instruction> insns = new ArrayList<>();
		impl.getInstructions().forEach(insns::add);
		return insns.get(index).getOpcode();
	}

	@Test
	void headIsTheFirstBodyInstruction() {
		assertEquals(List.of(3), SiteMatcher.match(METHODS.get("calls").getImplementation(), 3, at(Point.HEAD, null)));
	}

	@Test
	void invokeByTargetAndOrdinal() {
		List<Integer> all = match("calls", at(Point.INVOKE, "Lt/S;->a()I"));
		assertEquals(3, all.size());
		AtEntry second = new AtEntry(Point.INVOKE, "Lt/S;->a()I", 0, null, 1, Shift.BEFORE, null, null);
		assertEquals(List.of(all.get(1)), match("calls", second));
		AtEntry fourth = new AtEntry(Point.INVOKE, "Lt/S;->a()I", 0, null, 3, Shift.BEFORE, null, null);
		assertEquals(List.of(), match("calls", fourth));
	}

	@Test
	void invokeByConstantArgument() {
		List<Integer> all = match("flags", at(Point.INVOKE, "Lt/S;->flag(JZ)Z"));
		AtEntry flag222 = new AtEntry(Point.INVOKE, "Lt/S;->flag(JZ)Z", 0, "222L", -1, Shift.BEFORE, null, null);
		assertEquals(List.of(all.get(1)), match("flags", flag222));
	}

	@Test
	void fieldByOpcode() {
		assertEquals(2, match("fields", at(Point.FIELD, "Lt/S;->f:I")).size());
		List<Integer> gets = match("fields", new AtEntry(Point.FIELD, "Lt/S;->f:I", AtEntry.GETFIELD, null, -1, Shift.BEFORE, null, null));
		assertEquals(1, gets.size());
		assertEquals(Opcode.IGET, opcode("fields", gets.get(0)));
	}

	@Test
	void newMatchesNewInstance() {
		List<Integer> news = match("news", at(Point.NEW, "Ljava/lang/StringBuilder;"));
		assertEquals(1, news.size());
		assertEquals(Opcode.NEW_INSTANCE, opcode("news", news.get(0)));
	}

	@Test
	void constantMatchesStringAndFloatBits() {
		List<Integer> strings = match("consts", new AtEntry(Point.CONSTANT, null, 0, "\"x\"", -1, Shift.BEFORE, null, null));
		assertEquals(1, strings.size());
		assertEquals(Opcode.CONST_STRING, opcode("consts", strings.get(0)));
		assertEquals(1, match("consts", new AtEntry(Point.CONSTANT, null, 0, "1.5f", -1, Shift.BEFORE, null, null)).size());
		assertEquals(0, match("consts", new AtEntry(Point.CONSTANT, null, 0, "2.5f", -1, Shift.BEFORE, null, null)).size());
	}

	@Test
	void sliceLimitsMatches() {
		AtEntry afterB = new AtEntry(Point.INVOKE, "Lt/S;->a()I", 0, null, -1, Shift.BEFORE, at(Point.INVOKE, "Lt/S;->b()I"), null);
		List<Integer> all = match("sliced", at(Point.INVOKE, "Lt/S;->a()I"));
		assertEquals(all.subList(1, 3), match("sliced", afterB));
		AtEntry beforeB = new AtEntry(Point.INVOKE, "Lt/S;->a()I", 0, null, -1, Shift.BEFORE, null, at(Point.INVOKE, "Lt/S;->b()I"));
		assertEquals(all.subList(0, 1), match("sliced", beforeB));
	}

	@Test
	void returnAndTail() {
		List<Integer> returns = match("returns", at(Point.RETURN, null));
		assertEquals(2, returns.size());
		assertEquals(List.of(returns.get(1)), match("returns", at(Point.TAIL, null)));
	}

	@Test
	void realReturnRightAfterACancelPathStillMatches() {
		// cancel path of an int method: getter, move-result, return; then the method's own return
		MethodReference getter = new ImmutableMethodReference("Lb/api/CallbackInfoReturnable;", "getReturnValueI", List.of(), "I");
		List<Instruction> insns = List.of(new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 2, 0, 0, 0, 0, getter),
				new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0), new ImmutableInstruction11x(Opcode.RETURN, 0),
				new ImmutableInstruction11x(Opcode.RETURN, 1));
		assertEquals(List.of(3), SiteMatcher.match(insns, 0, at(Point.RETURN, null)));
	}

	@Test
	void constructionWithCopiedReferenceIsNotFollowed() {
		TypeReference type = new ImmutableTypeReference("Ljava/lang/Object;");
		MethodReference init = new ImmutableMethodReference("Ljava/lang/Object;", "<init>", List.of(), "V");
		List<Instruction> direct = List.of(new ImmutableInstruction21c(Opcode.NEW_INSTANCE, 0, type),
				new ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 1, 0, 0, 0, 0, 0, init), new ImmutableInstruction10x(Opcode.RETURN_VOID));
		assertEquals(1, SiteMatcher.constructorCall(direct, 0));
		List<Instruction> copied = List.of(new ImmutableInstruction21c(Opcode.NEW_INSTANCE, 0, type),
				new ImmutableInstruction12x(Opcode.MOVE_OBJECT, 1, 0),
				new ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 1, 0, 0, 0, 0, 0, init), new ImmutableInstruction10x(Opcode.RETURN_VOID));
		assertEquals(-1, SiteMatcher.constructorCall(copied, 0));
	}
}
