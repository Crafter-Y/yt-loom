package ytloom.runtime.dex;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ytloom.runtime.LoomPatchException;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.sites.AtEntry;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InjectApplierTest {
	static final String TARGET = "package t;\n"
			+ "public class Target {\n"
			+ "\tpublic int made;\n"
			+ "\tpublic Target() { made = 1; }\n"
			+ "\tpublic int two(boolean c) { if (c) return 1; return 2; }\n"
			+ "\tpublic static java.util.List<String> log = new java.util.ArrayList<>();\n"
			+ "\tpublic static void helper() { log.add(\"h\"); }\n"
			+ "\tpublic void steps() { log.add(\"a\"); helper(); log.add(\"b\"); }\n"
			+ "}\n";

	@BeforeEach
	void reset() {
		SiteBridges.calls.clear();
		Bridges.reset();
	}

	static AtEntry at(AtEntry.Point point) {
		return new AtEntry(point, null, 0, null, -1, AtEntry.Shift.BEFORE, null, null);
	}

	static final AtEntry HELPER = new AtEntry(AtEntry.Point.INVOKE, "Lt/Target;->helper()V", 0, null, -1, AtEntry.Shift.BEFORE, null, null);

	static InjectEntry entry(String name, String desc, String bridge, String bridgeDesc, AtEntry at) {
		return new InjectEntry("p", "Lt/Target;", name, desc, false, false, SiteBridges.TYPE, bridge, bridgeDesc,
				Bridges.CI, "INJECT", at, -1, null, 1, List.of());
	}

	@SuppressWarnings("unchecked")
	static List<String> log(DexRoundTrip trip) throws Exception {
		return (List<String>) trip.loaded.getField("log").get(null);
	}

	static DexRoundTrip apply(String method, InjectEntry entry) throws Exception {
		return DexRoundTrip.edit(TARGET, Map.of(method, m -> InjectApplier.apply(m, entry)));
	}

	@Test
	void returnInjectSeesEveryReturnValue() throws Exception {
		DexRoundTrip trip = apply("two", entry("two", "(Z)I", "plusTen", "(ILjava/lang/Object;Z)I", at(AtEntry.Point.RETURN), 2));
		assertEquals(11, SiteEditsTest.run(trip, "two", true));
		assertEquals(12, SiteEditsTest.run(trip, "two", false));
	}

	@Test
	void tailInjectRunsBeforeLastReturnOnly() throws Exception {
		DexRoundTrip trip = apply("two", entry("two", "(Z)I", "plusTen", "(ILjava/lang/Object;Z)I", at(AtEntry.Point.TAIL), 2));
		assertEquals(1, SiteEditsTest.run(trip, "two", true));
		assertEquals(12, SiteEditsTest.run(trip, "two", false));
	}

	@Test
	void returnInjectInConstructorRunsAfterBody() throws Exception {
		DexRoundTrip trip = apply("<init>", entry("<init>", "()V", "afterInit", "(Ljava/lang/Object;)" + Bridges.CI,
				at(AtEntry.Point.RETURN)));
		trip.loaded.getConstructor().newInstance();
		assertEquals(List.of(List.of("afterInit", 1)), SiteBridges.calls);
	}

	static InjectEntry entry(String name, String desc, String bridge, String bridgeDesc, AtEntry at, int expected) {
		return new InjectEntry("p", "Lt/Target;", name, desc, false, false, SiteBridges.TYPE, bridge, bridgeDesc,
				Bridges.CI, "INJECT", at, -1, null, expected, List.of());
	}

	@Test
	void cancellableInjectAtInvokeReturnsEarly() throws Exception {
		InjectEntry inject = new InjectEntry("p", "Lt/Target;", "steps", "()V", false, true, Bridges.TYPE, "self",
				"(Ljava/lang/Object;)" + Bridges.CI, Bridges.CI, "INJECT", HELPER, -1, null, 1, List.of());
		DexRoundTrip trip = apply("steps", inject);
		log(trip).clear();
		Bridges.cancel = true;
		SiteEditsTest.run(trip, "steps");
		assertEquals(List.of("a"), log(trip));
	}

	@Test
	void shiftAfterSeesCallDone() throws Exception {
		AtEntry after = new AtEntry(AtEntry.Point.INVOKE, "Lt/Target;->helper()V", 0, null, -1, AtEntry.Shift.AFTER, null, null);
		DexRoundTrip trip = apply("steps", entry("steps", "()V", "logSize", "(Ljava/lang/Object;)" + Bridges.CI, after));
		log(trip).clear();
		SiteEditsTest.run(trip, "steps");
		assertEquals(List.of(List.of("logSize", 2)), SiteBridges.calls);
		assertEquals(List.of("a", "h", "b"), log(trip));
	}

	@Test
	void patchTimeCountMismatchFails() {
		InjectEntry inject = entry("steps", "()V", "logSize", "(Ljava/lang/Object;)" + Bridges.CI, HELPER, 2);
		LoomPatchException e = assertThrows(LoomPatchException.class, () -> apply("steps", inject));
		assertTrue(e.getMessage().contains("2") && e.getMessage().contains("1") && e.getMessage().contains("helper"), e.getMessage());
	}

	@Test
	void countIsTakenBeforeTailAndOrdinal() {
		// the build saw one return; another patch added a second, so TAIL would silently pick a different one
		InjectEntry tail = entry("two", "(Z)I", "plusTen", "(ILjava/lang/Object;Z)I", at(AtEntry.Point.TAIL), 1);
		assertThrows(LoomPatchException.class, () -> apply("two", tail));
		AtEntry first = new AtEntry(AtEntry.Point.RETURN, null, 0, null, 0, AtEntry.Shift.BEFORE, null, null);
		InjectEntry ordinal = entry("two", "(Z)I", "plusTen", "(ILjava/lang/Object;Z)I", first, 1);
		assertThrows(LoomPatchException.class, () -> apply("two", ordinal));
	}
}
