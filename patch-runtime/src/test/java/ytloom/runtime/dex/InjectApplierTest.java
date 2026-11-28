package ytloom.runtime.dex;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.sites.AtEntry;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InjectApplierTest {
	static final String TARGET = "package t;\n"
			+ "public class Target {\n"
			+ "\tpublic int made;\n"
			+ "\tpublic Target() { made = 1; }\n"
			+ "\tpublic int two(boolean c) { if (c) return 1; return 2; }\n"
			+ "}\n";

	@BeforeEach
	void reset() {
		SiteBridges.calls.clear();
	}

	static AtEntry at(AtEntry.Point point) {
		return new AtEntry(point, null, 0, null, -1, AtEntry.Shift.BEFORE, null, null);
	}

	static InjectEntry entry(String name, String desc, String bridge, String bridgeDesc, AtEntry at) {
		return new InjectEntry("p", "Lt/Target;", name, desc, false, false, SiteBridges.TYPE, bridge, bridgeDesc,
				Bridges.CI, "INJECT", at, -1, null);
	}

	static DexRoundTrip apply(String method, InjectEntry entry) throws Exception {
		return DexRoundTrip.edit(TARGET, Map.of(method, m -> InjectApplier.apply(m, entry)));
	}

	@Test
	void returnInjectSeesEveryReturnValue() throws Exception {
		DexRoundTrip trip = apply("two", entry("two", "(Z)I", "plusTen", "(ILjava/lang/Object;Z)I", at(AtEntry.Point.RETURN)));
		assertEquals(11, SiteEditsTest.run(trip, "two", true));
		assertEquals(12, SiteEditsTest.run(trip, "two", false));
	}

	@Test
	void tailInjectRunsBeforeLastReturnOnly() throws Exception {
		DexRoundTrip trip = apply("two", entry("two", "(Z)I", "plusTen", "(ILjava/lang/Object;Z)I", at(AtEntry.Point.TAIL)));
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
}
