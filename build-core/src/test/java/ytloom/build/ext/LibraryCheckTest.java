package ytloom.build.ext;

import org.junit.jupiter.api.Test;
import ytloom.build.testing.World;
import ytloom.build.testing.Compiled;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class LibraryCheckTest {
	static int counter;

	static Path lib(Map<String, String> files) throws Exception {
		Path dir = Files.createDirectories(Path.of("build/library-check-test/lib-" + counter++));
		for (Map.Entry<String, String> e : files.entrySet()) {
			Path file = dir.resolve(e.getKey());
			Files.createDirectories(file.getParent());
			Files.writeString(file, e.getValue());
		}
		return dir;
	}

	@Test
	void cleanLibraryHasNoWarnings() throws Exception {
		Path lib = lib(Map.of("a/B.class", "", "META-INF/MANIFEST.MF", "", "META-INF/a.kotlin_module", "",
				"kotlin/kotlin.kotlin_builtins", "", "META-INF/proguard/a.pro", ""));
		assertEquals(List.of(), LibraryCheck.checkFiles(List.of(lib)));
	}

	@Test
	void unsupportedFilesWarn() throws Exception {
		Path lib = lib(Map.of("META-INF/services/a.Spi", "a.Impl", "lib/arm64-v8a/libx.so", "", "a/data.txt", "", "a/NOTICE", "", "a/A.kotlin_metadata", "",
				"Loose.class", ""));
		String warnings = String.join("\n", LibraryCheck.checkFiles(List.of(lib)));
		assertTrue(warnings.contains("ServiceLoader services") && warnings.contains("a.Spi"), warnings);
		assertTrue(warnings.contains("native libraries") && warnings.contains("libx.so"), warnings);
		assertTrue(warnings.contains("resource files") && warnings.contains("a/data.txt") && !warnings.contains("NOTICE") && !warnings.contains("kotlin_metadata"), warnings);
		assertTrue(warnings.contains("without a package") && warnings.contains("Loose.class"), warnings);
	}

	@Test
	void aarWarns() throws Exception {
		Path aar = Files.createDirectories(Path.of("build/library-check-test")).resolve("x.aar");
		Files.write(aar, new byte[0]);
		assertEquals(List.of("x.aar is an Android library (AAR); its classes and resources are not shipped"),
				LibraryCheck.checkFiles(List.of(aar)));
	}

	@Test
	void missingClassesWarnByPackage() {
		Map<String, byte[]> shipped = new HashMap<>(Compiled.classes(Map.of(
				"a.Uses", "package a;\npublic class Uses {\n\tpublic Object f() { return new opt.Gone(); }\n"
						+ "\tpublic String g(you.Tube t) { return t.toString() + new Shipped(); }\n}\n",
				"a.Shipped", "package a;\npublic class Shipped {}\n",
				"opt.Gone", "package opt;\npublic class Gone {}\n",
				"you.Tube", "package you;\npublic class Tube {}\n")));
		shipped.remove("opt/Gone");
		shipped.remove("you/Tube");

		Predicate<String> platform = LibraryCheck.platform(World.get().platformJar());

		List<String> warnings = LibraryCheck.checkMissing("x.jar", shipped,
				name -> shipped.containsKey(name) || platform.test(name) || name.equals("you/Tube"));

		assertEquals(1, warnings.size(), warnings.toString());
		assertTrue(warnings.getFirst().startsWith("x.jar references") && warnings.getFirst().endsWith(": opt.Gone"), warnings.getFirst());
	}

	@Test
	void transformsUsingLibrariesWarn() {
		Map<String, byte[]> transforms = new HashMap<>(Compiled.classes(Map.of(
				"t.T", "package t;\npublic class T {\n\tObject f() { return new lib.Util(); }\n}\n",
				"lib.Util", "package lib;\npublic class Util {}\n")));
		transforms.remove("lib/Util");

		assertEquals(List.of("Resource transform t.T uses runtime dependencies, which are not available while patching: lib.Util"),
				LibraryCheck.checkTransforms(transforms, Set.of("lib/Util", "kotlin/Unit")));
	}
}
