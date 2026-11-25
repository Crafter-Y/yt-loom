package ytloom.runtime.dex;

import org.junit.jupiter.api.Test;
import ytloom.runtime.data.OptionEntry;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class OptionWriterTest {
	private static OptionEntry option(String field, String type, Object defaultValue) {
		return new OptionEntry(field, type, "t/Target", field, defaultValue, "", "", false, null);
	}

	private static Class<?> patched(String source, Map<OptionEntry, Object> values) throws Exception {
		return DexRoundTrip.run(source, Map.of(), cls -> List.of(OptionWriter.clinit(cls, values))).loaded;
	}

	@Test
	void setsEveryTypeOverTheConstantDefaults() throws Exception {
		Map<OptionEntry, Object> values = new LinkedHashMap<>();
		values.put(option("name", OptionEntry.STRING, "default"), "set");
		values.put(option("on", OptionEntry.BOOLEAN, false), true);
		values.put(option("count", OptionEntry.INT, 1), 100_000);
		values.put(option("big", OptionEntry.LONG, 2L), 1L << 40);

		Class<?> cls = patched("package t;\npublic class Target {\n"
				+ "\tpublic static String name = \"default\";\n"
				+ "\tpublic static boolean on = false;\n"
				+ "\tpublic static int count = 1;\n"
				+ "\tpublic static long big = 2L;\n"
				+ "}\n", values);

		assertEquals("set", cls.getField("name").get(null));
		assertEquals(true, cls.getField("on").get(null));
		assertEquals(100_000, cls.getField("count").get(null));
		assertEquals(1L << 40, cls.getField("big").get(null));
	}

	@Test
	void runsAfterTheInitializersOwnCodeOnEveryPath() throws Exception {
		// Both branches end in the initializer's return; the other static field keeps what the initializer computed.
		Class<?> cls = patched("package t;\npublic class Target {\n"
				+ "\tpublic static String name;\n"
				+ "\tpublic static String other;\n"
				+ "\tstatic {\n"
				+ "\t\tif (System.nanoTime() > 0) { name = \"a\"; other = \"positive\"; } else { name = \"b\"; other = \"negative\"; }\n"
				+ "\t}\n"
				+ "}\n", Map.of(option("name", OptionEntry.STRING, null), "set"));

		assertEquals("set", cls.getField("name").get(null));
		assertEquals("positive", cls.getField("other").get(null));
	}

	@Test
	void setsNullString() throws Exception {
		Map<OptionEntry, Object> values = new LinkedHashMap<>();
		values.put(option("name", OptionEntry.STRING, "default"), null);

		Class<?> cls = patched("package t;\npublic class Target {\n\tpublic static String name = \"default\";\n}\n", values);

		assertNull(cls.getField("name").get(null));
	}
}
