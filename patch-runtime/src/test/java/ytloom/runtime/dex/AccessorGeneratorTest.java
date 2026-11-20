package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.iface.Method;
import org.junit.jupiter.api.Test;
import ytloom.runtime.data.AccessorNames;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AccessorGeneratorTest {
	static final String TARGET = "package t;\n"
			+ "public class Target {\n"
			+ "\tprivate int secret(int x) { return x + 1; }\n"
			+ "\tlong pkg(long x, String s) { return x + s.length(); }\n"
			+ "\tprivate static String st(String s) { return s.concat(\"!\"); }\n"
			+ "\tprivate void touch() { touched = true; }\n"
			+ "\tpublic boolean touched;\n"
			+ "}\n";

	static final Set<String> TARGETS = Set.of("secret", "pkg", "st", "touch");

	static DexRoundTrip trip() throws Exception {
		return DexRoundTrip.run(TARGET, Map.of(), cls -> {
			List<Method> accessors = new ArrayList<>();
			for (Method m : cls.getMethods()) {
				if (!TARGETS.contains(m.getName())) continue;
				accessors.add(AccessorGenerator.generate(cls, m, AccessorNames.of("p", m.getName(), desc(m))));
			}
			return accessors;
		});
	}

	static String desc(Method m) {
		return "(" + String.join("", m.getParameterTypes()) + ")" + m.getReturnType();
	}

	static java.lang.reflect.Method accessor(Class<?> cls, String name) {
		for (java.lang.reflect.Method m : cls.getDeclaredMethods()) {
			if (m.getName().startsWith(AccessorNames.PREFIX + "p$call$" + name + "$")) return m;
		}
		throw new AssertionError("no accessor for " + name);
	}

	@Test
	void publicStaticAccessorsCallNonPublicMethods() throws Exception {
		DexRoundTrip trip = trip();
		Class<?> cls = trip.loaded;
		Object target = cls.getConstructor().newInstance();
		assertEquals(6, accessor(cls, "secret").invoke(null, target, 5));
		assertEquals(13L, accessor(cls, "pkg").invoke(null, target, 10L, "abc"));
		assertEquals("a!", accessor(cls, "st").invoke(null, "a"));
		accessor(cls, "touch").invoke(null, target);
		assertTrue((Boolean) cls.getField("touched").get(target));
	}

	@Test
	void accessorNamesAreStableAndDifferPerDescriptor() {
		assertEquals(AccessorNames.of("p", "a", "(I)V"), AccessorNames.of("p", "a", "(I)V"));
		assertNotEquals(AccessorNames.of("p", "a", "(I)V"), AccessorNames.of("p", "a", "(J)V"));
		assertTrue(AccessorNames.of("p", "a", "(I)V").startsWith("$loom$p$call$a$"));
	}
}
