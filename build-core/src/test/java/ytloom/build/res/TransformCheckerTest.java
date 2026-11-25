package ytloom.build.res;

import org.junit.jupiter.api.Test;
import ytloom.build.Problems;
import ytloom.build.testing.Compiled;
import ytloom.build.testing.World;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformCheckerTest {
	private static final String HEADER = "package t;\nimport ytloom.api.res.*;\n";

	private static List<String> check(Map<String, String> sources) {
		Map<String, byte[]> classes = Compiled.classes(sources, World.get().namedJar());
		Problems problems = new Problems();
		TransformChecker.check("t/T", classes, problems);
		return problems.list();
	}

	@Test
	void transformUsingJdkResourceApiAndNestedClassesPasses() {
		assertEquals(List.of(), check(Map.of("t.T", HEADER
				+ "@ResourceTransform public class T implements ResourceTransformer {\n"
				+ "\tstatic class Helper { static String upper(String s) { return s.toUpperCase(); } }\n"
				+ "\tpublic void apply(ResourceContext res) {\n"
				+ "\t\tjava.util.function.Function<String, String> f = Helper::upper;\n"
				+ "\t\tres.xml(\"res/layout/a.xml\").find(\"//a\").elements().forEach(e -> e.setAttribute(\"b\", f.apply(res.version())));\n"
				+ "\t}\n}\n")));
	}

	@Test
	void transformUsingMixinFails() {
		List<String> problems = check(Map.of(
				"t.M", "package t;\n@ytloom.api.Mixin(com.example.Player.class) public class M { public static void hi() {} }\n",
				"t.T", HEADER
						+ "@ResourceTransform public class T implements ResourceTransformer {\n"
						+ "\tpublic void apply(ResourceContext res) { M.hi(); }\n}\n"));

		assertEquals(1, problems.size(), problems.toString());
		assertTrue(problems.get(0).contains("t.T") && problems.get(0).contains("t.M"), problems.get(0));
	}

	@Test
	void transformUsingYoutubeClassFails() {
		List<String> problems = check(Map.of("t.T", HEADER
				+ "@ResourceTransform public class T implements ResourceTransformer {\n"
				+ "\tstatic class Inner { Object p = new com.example.Player(); }\n"
				+ "\tpublic void apply(ResourceContext res) { new Inner(); }\n}\n"));

		assertEquals(1, problems.size(), problems.toString());
		assertTrue(problems.get(0).contains("com.example.Player") && problems.get(0).contains("t.T$Inner"), problems.get(0));
	}

	@Test
	void staxFails() {
		// Android has DOM, SAX, XPath and transform, but no javax.xml.stream.
		List<String> problems = check(Map.of("t.T", HEADER
				+ "@ResourceTransform public class T implements ResourceTransformer {\n"
				+ "\tpublic void apply(ResourceContext res) { javax.xml.stream.XMLInputFactory.newInstance(); }\n}\n"));

		assertEquals(1, problems.size(), problems.toString());
		assertTrue(problems.get(0).contains("javax.xml.stream.XMLInputFactory"), problems.get(0));
	}

	@Test
	void transformNestedInMixinPasses() {
		Map<String, byte[]> classes = Compiled.classes(Map.of("t.M", "package t;\nimport ytloom.api.res.*;\n"
				+ "@ytloom.api.Mixin(com.example.Player.class) public class M {\n"
				+ "\t@ResourceTransform public static class T implements ResourceTransformer {\n"
				+ "\t\tpublic void apply(ResourceContext res) {}\n\t}\n}\n"), World.get().namedJar());
		Problems problems = new Problems();

		TransformChecker.check("t/M$T", classes, problems);

		assertEquals(List.of(), problems.list());
	}

	@Test
	void transformNeedsInterfaceAndPublicNoArgCtor() {
		List<String> problems = check(Map.of("t.T", HEADER
				+ "@ResourceTransform public class T {\n\tT(int x) {}\n}\n"));

		assertEquals(2, problems.size(), problems.toString());
		assertTrue(problems.get(0).contains("ResourceTransformer"), problems.get(0));
		assertTrue(problems.get(1).contains("public no-arg constructor"), problems.get(1));
	}

	@Test
	void nestedClassNewerThanJava17Fails() {
		Map<String, byte[]> classes = new java.util.HashMap<>(Compiled.classes(Map.of("t.T", HEADER
				+ "@ResourceTransform public class T implements ResourceTransformer {\n"
				+ "\tstatic class Inner {}\n"
				+ "\tpublic void apply(ResourceContext res) { new Inner(); }\n}\n"), World.get().namedJar()));
		byte[] inner = classes.get("t/T$Inner").clone();
		inner[6] = 0;
		inner[7] = 65; // Java 21
		classes.put("t/T$Inner", inner);
		Problems problems = new Problems();

		TransformChecker.check("t/T", classes, problems);

		assertEquals(1, problems.list().size(), problems.list().toString());
		String problem = problems.list().get(0);
		assertTrue(problem.contains("t.T$Inner") && problem.contains("Java 21") && problem.contains("Java 17"), problem);
	}
}
