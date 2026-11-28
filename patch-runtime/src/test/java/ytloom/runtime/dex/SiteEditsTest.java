package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction32x;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.sites.SiteMatcher;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SiteEditsTest {
	static final String TARGET = "package t;\n"
			+ "public class Target {\n"
			+ "\tpublic static int twice(int v) { return v * 2; }\n"
			+ "\tpublic static long sum(long x, long y) { return x + y; }\n"
			+ "\tpublic static double times(long a, double b) { return a * b; }\n"
			+ "\tpublic int reassign(int x) { x = x + 1; return twice(x); }\n"
			+ "\tpublic int callTwice(int v) { return twice(v); }\n"
			+ "\tpublic long mix(int a, long b) { int c = twice(a); return sum(b, c); }\n"
			+ "\tpublic String greet(String s) { return s.concat(\"!\"); }\n"
			+ "\tpublic Object make(int n) { Object made = new StringBuilder(\"x\"); return n > 0 ? made : null; }\n"
			+ "\tpublic int pick(boolean b) { int r; if (b) { r = 5; } else { r = 7; } return twice(r); }\n"
			+ "\tpublic int guarded(int v) { try { return twice(v); } catch (IllegalStateException e) { return -1; } }\n"
			+ "\tpublic double wide(long a, double b, int c) {\n"
			+ "\t\tlong x1 = a + c; long x2 = x1 * 3; long x3 = x2 - a; double y1 = b * 2; double y2 = y1 + x3;\n"
			+ "\t\tlong r = sum(x3, x2); return times(r, y2);\n"
			+ "\t}\n"
			+ "}\n";

	@BeforeEach
	void reset() {
		SiteBridges.calls.clear();
		Bridges.reset();
	}

	static MethodReference bridge(String name, String desc) {
		return new ImmutableMethodReference(SiteBridges.TYPE, name, EntryInjector.parameterTypes(desc), EntryInjector.returnType(desc));
	}

	static int index(MethodFrame f, Predicate<Instruction> p) {
		List<BuilderInstruction> insns = f.code().getInstructions();
		for (int i = 0; i < insns.size(); i++) if (p.test(insns.get(i))) return i;
		throw new AssertionError("no such instruction");
	}

	static Predicate<Instruction> calls(String name) {
		return i -> i.getOpcode().name().startsWith("INVOKE")
				&& ((MethodReference) ((ReferenceInstruction) i).getReference()).getName().equals(name);
	}

	/** The move-result right after the call to {@code name}. */
	static int resultOf(MethodFrame f, String name) {
		return index(f, calls(name)) + 1;
	}

	static UnaryOperator<Method> replace(String call, MethodReference bridge) {
		return m -> {
			MethodFrame f = MethodFrame.open(m);
			SiteEdits.replaceInvoke(f, index(f, calls(call)), bridge);
			return f.finish();
		};
	}

	static UnaryOperator<Method> observeResult(String call, String type, MethodReference bridge) {
		return m -> {
			MethodFrame f = MethodFrame.open(m);
			int i = resultOf(f, call);
			SiteEdits.passValueAfter(f, i, ((OneRegisterInstruction) f.code().getInstructions().get(i)).getRegisterA(), type, bridge);
			return f.finish();
		};
	}

	static Object run(DexRoundTrip trip, String name, Object... args) throws Exception {
		Object target = trip.loaded.getConstructor().newInstance();
		for (java.lang.reflect.Method m : trip.loaded.getMethods()) {
			if (m.getName().equals(name)) return m.invoke(target, args);
		}
		throw new NoSuchMethodException(name);
	}

	static long markers(Method m) {
		long n = 0;
		for (Instruction i : m.getImplementation().getInstructions()) {
			if (i.getOpcode() == Opcode.CONST_16 && ((NarrowLiteralInstruction) i).getNarrowLiteral() == MethodFrame.MARKER) n++;
		}
		return n;
	}

	@Test
	void frameKeepsArgumentsAfterBodyOverwritesThem() throws Exception {
		DexRoundTrip trip = DexRoundTrip.edit(TARGET, Map.of("reassign",
				observeResult("twice", "I", bridge("observe", "(ILjava/lang/Object;I)I"))));
		assertEquals(12, run(trip, "reassign", 5));
		assertEquals(List.of(List.of("observe", 12, 5)), SiteBridges.calls);
	}

	@Test
	void replaceInvokeKeepsMoveResult() throws Exception {
		DexRoundTrip trip = DexRoundTrip.edit(TARGET, Map.of("callTwice",
				replace("twice", bridge("quadruple", "(ILjava/lang/Object;I)I"))));
		assertEquals(12, run(trip, "callTwice", 3));
		assertEquals(List.of(List.of("quadruple", 3, 3)), SiteBridges.calls);
	}

	@Test
	void secondEditGrowsFrameAndKeepsFirst() throws Exception {
		UnaryOperator<Method> first = observeResult("twice", "I", bridge("observeA", "(ILjava/lang/Object;IJ)I"));
		UnaryOperator<Method> second = replace("sum", bridge("add", "(JJLjava/lang/Object;IJ)J"));
		DexRoundTrip trip = DexRoundTrip.edit(TARGET, Map.of("mix", m -> second.apply(first.apply(m))));
		assertEquals(16L, run(trip, "mix", 3, 10L));
		assertEquals(List.of(List.of("observeA", 6, 3, 10L), List.of("add", 10L, 6L, 3, 10L)), SiteBridges.calls);
		assertEquals(1, markers(trip.injected.get("mix")));
	}

	@Test
	void headBlocksStillReEmittedAfterFrame() throws Exception {
		InjectEntry head = DexRoundTrip.entry("greet", "(Ljava/lang/String;)Ljava/lang/String;", false, false, "withString",
				"(Ljava/lang/Object;Ljava/lang/String;)" + Bridges.CI);
		InjectEntry second = DexRoundTrip.entry("greet", "(Ljava/lang/String;)Ljava/lang/String;", false, false, "second",
				"(Ljava/lang/Object;Ljava/lang/String;)" + Bridges.CI);
		UnaryOperator<Method> site = replace("concat",
				bridge("concat", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/String;"));
		DexRoundTrip trip = DexRoundTrip.edit(TARGET, Map.of("greet",
				m -> EntryInjector.inject(site.apply(EntryInjector.inject(m, head)), second)));
		assertEquals("hi!", run(trip, "greet", "hi"));
		assertEquals(2, Bridges.calls.size(), "both head blocks ran");
		assertEquals(List.of("second", "hi"), Bridges.calls.get(1));
		assertEquals(List.of(List.of("concat", "hi", "!", "hi")), SiteBridges.calls);
	}

	@Test
	void reusesFrameOfAnotherBundle() throws Exception {
		UnaryOperator<Method> ours = replace("concat",
				bridge("concat", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/String;"));
		// Another bundle's edit, after ours, on the result of our bridge call.
		UnaryOperator<Method> theirs = observeResult("concat", "Ljava/lang/String;",
				bridge("mark", "(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/String;"));
		DexRoundTrip once = DexRoundTrip.edit(TARGET, Map.of("greet", ours));
		DexRoundTrip both = DexRoundTrip.edit(TARGET, Map.of("greet", m -> theirs.apply(ours.apply(m))));
		assertEquals("hi!?", run(both, "greet", "hi"));
		assertEquals(1, markers(both.injected.get("greet")));
		assertEquals(once.injected.get("greet").getImplementation().getRegisterCount(),
				both.injected.get("greet").getImplementation().getRegisterCount(), "the second edit reuses the frame's scratch");
	}

	@Test
	void foreignCopyRunIsBody() throws Exception {
		UnaryOperator<Method> foreign = m -> {
			MutableMethodImplementation expanded = foreignCopyRun(m, 2);
			return new ImmutableMethod(m.getDefiningClass(), m.getName(),
					m.getParameters(), m.getReturnType(), m.getAccessFlags(), null, null, expanded);
		};
		UnaryOperator<Method> ours = replace("twice", bridge("quadruple", "(ILjava/lang/Object;I)I"));
		DexRoundTrip trip = DexRoundTrip.edit(TARGET, Map.of("callTwice", m -> ours.apply(foreign.apply(m))));
		assertEquals(12, run(trip, "callTwice", 3));
		assertEquals(List.of(List.of("quadruple", 3, 3)), SiteBridges.calls);
		assertEquals(1, markers(trip.injected.get("callTwice")));
	}

	@Test
	void jumpToSiteRunsReplacement() throws Exception {
		DexRoundTrip trip = DexRoundTrip.edit(TARGET, Map.of("pick", m -> {
			MethodFrame f = MethodFrame.open(m);
			int i = index(f, calls("twice"));
			BuilderInstruction site = f.code().getInstructions().get(i);
			assertFalse(site.getLocation().getLabels().isEmpty(), "precondition: the call is a jump target");
			SiteEdits.replaceInvoke(f, i, bridge("count", "(ILjava/lang/Object;Z)I"));
			return f.finish();
		}));
		assertEquals(10, run(trip, "pick", true));
		assertEquals(14, run(trip, "pick", false));
		assertEquals(List.of(List.of("count", 5), List.of("count", 7)), SiteBridges.calls);
	}

	@Test
	void handlerExceptionCaughtByEnclosingTry() throws Exception {
		DexRoundTrip trip = DexRoundTrip.edit(TARGET, Map.of("guarded", replace("twice", bridge("fail", "(ILjava/lang/Object;I)I"))));
		assertEquals(-1, run(trip, "guarded", 3));
	}

	@Test
	void wideValuesAndManyRegisters() throws Exception {
		UnaryOperator<Method> first = observeResult("sum", "J", bridge("observeWide", "(JLjava/lang/Object;JDI)J"));
		UnaryOperator<Method> second = replace("times", bridge("scale", "(JDLjava/lang/Object;JDI)D"));
		DexRoundTrip trip = DexRoundTrip.edit(TARGET, Map.of("wide", m -> second.apply(first.apply(m))));
		// a=2, b=1.5, c=1: x1=3, x2=9, x3=7, y2=10, r=16
		assertEquals(160.0, run(trip, "wide", 2L, 1.5, 1));
		assertEquals(List.of(List.of("observeWide", 16L, 2L, 1.5, 1), List.of("scale", 16L, 10.0, 2L, 1.5, 1)), SiteBridges.calls);
	}

	@Test
	void replaceConstructionMakesTheBridgeBuildTheObject() throws Exception {
		DexRoundTrip trip = DexRoundTrip.edit(TARGET, Map.of("make", m -> {
			MethodFrame f = MethodFrame.open(m);
			f.scratchBelowParams(1);
			int site = index(f, i -> i.getOpcode() == Opcode.NEW_INSTANCE);
			int init = SiteMatcher.constructorCall(f.code().getInstructions(), site);
			SiteEdits.replaceConstruction(f, site, init, bridge("build", "(Ljava/lang/String;Ljava/lang/Object;I)Ljava/lang/StringBuilder;"));
			return f.finish();
		}));
		assertEquals("y", run(trip, "make", 1).toString());
		assertEquals(List.of(List.of("build", "x", 1)), SiteBridges.calls);
	}

	/** What revanced-patches' {@code cloneMutableAndPreserveParameters} makes: more registers and parameter copies, no marker. */
	static MutableMethodImplementation foreignCopyRun(Method method, int extra) {
		int oldCount = method.getImplementation().getRegisterCount();
		MutableMethodImplementation impl = new MutableMethodImplementation(new ImmutableMethodImplementation(oldCount + extra,
				method.getImplementation().getInstructions(), method.getImplementation().getTryBlocks(),
				method.getImplementation().getDebugItems()));
		int oldReg = oldCount - MethodFrame.parameterRegisters(method);
		List<BuilderInstruction32x> copies = new ArrayList<>();
		if (!MethodFrame.isStatic(method)) copies.add(new BuilderInstruction32x(Opcode.MOVE_OBJECT_16, oldReg, oldReg++ + extra));
		for (CharSequence type : method.getParameterTypes()) {
			char c = type.charAt(0);
			Opcode op = c == 'J' || c == 'D' ? Opcode.MOVE_WIDE_16 : c == 'L' || c == '[' ? Opcode.MOVE_OBJECT_16 : Opcode.MOVE_16;
			copies.add(new BuilderInstruction32x(op, oldReg, oldReg + extra));
			oldReg += op == Opcode.MOVE_WIDE_16 ? 2 : 1;
		}
		for (int i = 0; i < copies.size(); i++) impl.addInstruction(i, copies.get(i));
		return impl;
	}
}
