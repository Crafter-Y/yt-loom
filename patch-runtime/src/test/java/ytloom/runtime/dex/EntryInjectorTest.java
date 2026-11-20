package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import ytloom.runtime.data.InjectEntry;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EntryInjectorTest {
	static final String TARGET = "package t;\n"
			+ "public class Target {\n"
			+ "\tpublic static java.util.List<String> log = new java.util.ArrayList<>();\n"
			+ "\tpublic static String last;\n"
			+ "\tpublic static boolean caught;\n"
			// No string "+": javac 17 emits invokedynamic, which dex2jar cannot turn back into JVM code.
			+ "\tpublic void withString(String s) { log.add(\"body \".concat(s)); }\n"
			+ "\tpublic void store(String s) { last = s; }\n"
			+ "\tpublic void nop() {}\n"
			+ "\tpublic static void snop() {}\n"
			+ "\tpublic int i() { log.add(\"body\"); return 1; }\n"
			+ "\tpublic long j() { log.add(\"body\"); return 1L; }\n"
			+ "\tpublic double d() { log.add(\"body\"); return 1.0; }\n"
			+ "\tpublic boolean z() { log.add(\"body\"); return false; }\n"
			+ "\tpublic Object o() { log.add(\"body\"); return \"body\"; }\n"
			+ "\tpublic String s() { log.add(\"body\"); return \"body\"; }\n"
			+ "\tpublic void many(long a, double b, Object c, int d, long e) { log.add(String.join(\" \", \"body\", String.valueOf(a), String.valueOf(b), String.valueOf(c), String.valueOf(d), String.valueOf(e))); }\n"
			+ "\tpublic void guarded() { try { log.add(\"try\"); } catch (RuntimeException e) { caught = true; } }\n"
			+ "}\n";

	static final String SELF = "(Ljava/lang/Object;)" + Bridges.CI;

	@BeforeEach
	void reset() {
		Bridges.reset();
	}

	static Object target(DexRoundTrip trip) throws Exception {
		Class<?> cls = trip.loaded;
		((List<?>) cls.getField("log").get(null)).clear();
		return cls.getConstructor().newInstance();
	}

	@SuppressWarnings("unchecked")
	static List<String> log(DexRoundTrip trip) throws Exception {
		return (List<String>) trip.loaded.getField("log").get(null);
	}

	static Object call(DexRoundTrip trip, Object target, String name, Object... args) throws Exception {
		for (java.lang.reflect.Method m : trip.loaded.getMethods()) {
			if (m.getName().equals(name)) return m.invoke(target, args);
		}
		throw new NoSuchMethodException(name);
	}

	static DexRoundTrip trip(InjectEntry... entries) throws Exception {
		Map<String, List<InjectEntry>> map = new HashMap<>();
		for (InjectEntry e : entries) map.computeIfAbsent(e.name(), k -> new ArrayList<>()).add(e);
		return DexRoundTrip.run(TARGET, map);
	}

	@Test
	void headRunsBridgeWithArgs() throws Exception {
		DexRoundTrip trip = trip(DexRoundTrip.entry("withString", "(Ljava/lang/String;)V", false, false, "withString",
				"(Ljava/lang/Object;Ljava/lang/String;)" + Bridges.CI));
		Object target = target(trip);
		call(trip, target, "withString", "x");
		assertEquals(List.of(List.of(target, "x")), Bridges.calls);
		assertEquals(List.of("body x"), log(trip));
	}

	@Test
	void cancelSkipsBody() throws Exception {
		DexRoundTrip trip = trip(DexRoundTrip.entry("withString", "(Ljava/lang/String;)V", false, true, "withString",
				"(Ljava/lang/Object;Ljava/lang/String;)" + Bridges.CI));
		Object target = target(trip);
		call(trip, target, "withString", "x");
		assertEquals(List.of("body x"), log(trip), "not cancelled: body runs");
		log(trip).clear();
		Bridges.cancel = true;
		call(trip, target, "withString", "y");
		assertEquals(List.of(), log(trip));
		assertEquals(2, Bridges.calls.size());
	}

	static InjectEntry returnable(String name, String ret) {
		return DexRoundTrip.entry(name, "()" + ret, false, true, "returnable", "(Ljava/lang/Object;)" + Bridges.CIR);
	}

	@ParameterizedTest
	@CsvSource({"i, I", "j, J", "d, D", "z, Z", "o, Ljava/lang/Object;", "s, Ljava/lang/String;"})
	void nonVoidCancelReturnsValue(String name, String ret) throws Exception {
		Object value = switch (name) {
			case "i" -> 5;
			case "j" -> 5L;
			case "d" -> 5.0;
			case "z" -> true;
			default -> "bridge";
		};
		DexRoundTrip trip = trip(returnable(name, ret));
		Object target = target(trip);
		assertNotEquals(value, call(trip, target, name), "not cancelled: original value");
		Bridges.cancel = true;
		Bridges.setValue = true;
		Bridges.value = value;
		log(trip).clear();
		assertEquals(value, call(trip, target, name));
		assertEquals(List.of(), log(trip));
	}

	@ParameterizedTest
	@CsvSource({"i, I", "j, J", "d, D", "z, Z", "o, Ljava/lang/Object;"})
	void nonVoidCancelUnsetReturnsDefault(String name, String ret) throws Exception {
		Object expected = switch (name) {
			case "i" -> 0;
			case "j" -> 0L;
			case "d" -> 0.0;
			case "z" -> false;
			default -> null;
		};
		DexRoundTrip trip = trip(returnable(name, ret));
		Bridges.cancel = true;
		assertEquals(expected, call(trip, target(trip), name));
	}

	@Test
	void wideAndManyParamsArriveIntact() throws Exception {
		DexRoundTrip trip = trip(DexRoundTrip.entry("many", "(JDLjava/lang/Object;IJ)V", false, true, "many",
				"(Ljava/lang/Object;JDLjava/lang/Object;IJ)" + Bridges.CI));
		Object target = target(trip);
		call(trip, target, "many", 1L << 40, 2.5, "c", 7, -3L);
		assertEquals(List.of(List.of(target, 1L << 40, 2.5, "c", 7, -3L)), Bridges.calls);
		assertEquals(List.of("body " + (1L << 40) + " 2.5 c 7 -3"), log(trip));
	}

	@Test
	void zeroLocalsExpands() throws Exception {
		DexRoundTrip trip = trip(
				DexRoundTrip.entry("nop", "()V", false, true, "self", SELF),
				DexRoundTrip.entry("snop", "()V", true, true, "none", "()" + Bridges.CI),
				DexRoundTrip.entry("store", "(Ljava/lang/String;)V", false, true, "withString",
						"(Ljava/lang/Object;Ljava/lang/String;)" + Bridges.CI));
		for (String name : List.of("nop", "snop", "store")) {
			Method before = trip.original.get(name);
			Method after = trip.injected.get(name);
			int params = before.getImplementation().getRegisterCount() - locals(before);
			assertEquals(0, locals(before), name + " has no locals in the fixture");
			assertEquals(params + 1, after.getImplementation().getRegisterCount(), name);
		}
		Object target = target(trip);
		call(trip, target, "nop");
		call(trip, null, "snop");
		call(trip, target, "store", "kept");
		assertEquals("kept", trip.loaded.getField("last").get(null), "parameters reach the original body");
		assertEquals(3, Bridges.calls.size());
		Bridges.cancel = true;
		call(trip, target, "store", "skipped");
		assertEquals("kept", trip.loaded.getField("last").get(null));
	}

	static int locals(Method m) {
		int params = (m.getAccessFlags() & 0x8) == 0 ? 1 : 0; // ACC_STATIC
		for (CharSequence p : m.getParameterTypes()) params += p.charAt(0) == 'J' || p.charAt(0) == 'D' ? 2 : 1;
		return m.getImplementation().getRegisterCount() - params;
	}

	@Test
	void nonCancellableKeepsRegisterCount() throws Exception {
		DexRoundTrip trip = trip(DexRoundTrip.entry("nop", "()V", false, false, "self", SELF));
		assertEquals(trip.original.get("nop").getImplementation().getRegisterCount(),
				trip.injected.get("nop").getImplementation().getRegisterCount());
		Instruction first = trip.injected.get("nop").getImplementation().getInstructions().iterator().next();
		assertEquals(Opcode.INVOKE_STATIC_RANGE, first.getOpcode());
		assertEquals("self", ((MethodReference) ((Instruction3rc) first).getReference()).getName());
		assertEquals(0, EntryInjector.requiredLocals(DexRoundTrip.entry("nop", "()V", false, false, "self", SELF)));
		assertEquals(1, EntryInjector.requiredLocals(DexRoundTrip.entry("nop", "()V", false, true, "self", SELF)));
		assertEquals(2, EntryInjector.requiredLocals(returnable("i", "I")));
	}

	@Test
	void tryBlockAtEntry() throws Exception {
		DexRoundTrip trip = trip(DexRoundTrip.entry("guarded", "()V", false, true, "self", SELF));
		assertEquals(0, trip.original.get("guarded").getImplementation().getTryBlocks().get(0).getStartCodeAddress(),
				"the fixture's try range must start at the first instruction");
		assertTrue(trip.injected.get("guarded").getImplementation().getTryBlocks().get(0).getStartCodeAddress() > 0,
				"after injection the try range starts after the injected code");
		Object target = target(trip);
		Bridges.toThrow = new IllegalStateException("from handler");
		InvocationTargetException e = assertThrows(InvocationTargetException.class, () -> call(trip, target, "guarded"));
		assertEquals("from handler", e.getCause().getMessage());
		assertFalse((Boolean) trip.loaded.getField("caught").get(null), "YouTube's catch must not swallow the handler's exception");
		Bridges.toThrow = null;
		call(trip, target, "guarded");
		assertEquals(List.of("try"), log(trip));
	}

	@Test
	void injectsRunInApplicationOrder() throws Exception {
		// First a logging inject, then a cancelling one (as a shared mixin and a later patch): like Mixin, the
		// first applied runs first, so the logger still sees the call.
		DexRoundTrip trip = trip(
				DexRoundTrip.entry("withString", "(Ljava/lang/String;)V", false, false, "second",
						"(Ljava/lang/Object;Ljava/lang/String;)" + Bridges.CI),
				DexRoundTrip.entry("withString", "(Ljava/lang/String;)V", false, true, "withString",
						"(Ljava/lang/Object;Ljava/lang/String;)" + Bridges.CI));
		Object target = target(trip);
		Bridges.cancel = true;
		call(trip, target, "withString", "x");
		assertEquals(List.of(List.of("second", "x"), List.of(target, "x")), Bridges.calls);
		assertEquals(List.of(), log(trip), "the cancelling inject still skips the body");
	}

	@Test
	void laterInjectExpandsAfterEarlierOne() throws Exception {
		// store(String) has no locals: the first inject needs none, the second (cancellable) forces an expansion.
		DexRoundTrip trip = trip(
				DexRoundTrip.entry("store", "(Ljava/lang/String;)V", false, false, "second",
						"(Ljava/lang/Object;Ljava/lang/String;)" + Bridges.CI),
				DexRoundTrip.entry("store", "(Ljava/lang/String;)V", false, true, "withString",
						"(Ljava/lang/Object;Ljava/lang/String;)" + Bridges.CI));
		Object target = target(trip);
		call(trip, target, "store", "kept");
		assertEquals("kept", trip.loaded.getField("last").get(null));
		assertEquals(List.of(List.of("second", "kept"), List.of(target, "kept")), Bridges.calls);
		assertEquals(trip.original.get("store").getImplementation().getRegisterCount() + 1,
				trip.injected.get("store").getImplementation().getRegisterCount(), "expanded once, by one register");
	}
}
