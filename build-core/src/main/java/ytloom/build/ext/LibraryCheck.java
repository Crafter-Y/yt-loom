package ytloom.build.ext;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Warns about what the shipped runtime dependencies need but the extension cannot provide. */
public final class LibraryCheck {
	private static final int EXAMPLES = 3;
	private static final String SERVICES = "META-INF/services/";
	/** Not resources: classes, native code, Kotlin metadata only kotlin-reflect reads. */
	private static final List<String> NOT_RESOURCES = List.of(".class", ".so", ".kotlin_builtins", ".kotlin_metadata");
	private static final List<String> LEGAL_FILES = List.of("LICENSE", "NOTICE", "README");

	private LibraryCheck() {
	}

	/** Problems inside each dependency file: AARs, services, native code, resources and unpackaged classes. */
	public static List<String> checkFiles(List<Path> runtimeJars) {
		List<String> warnings = new ArrayList<>();
		for (Path jar : runtimeJars) {
			String lib = jar.getFileName().toString();
			if (lib.endsWith(".aar")) {
				warnings.add(lib + " is an Android library (AAR); its classes and resources are not shipped");
			} else {
				checkEntries(lib, entries(jar), warnings);
			}
		}
		return warnings;
	}

	private static void checkEntries(String lib, List<String> entries, List<String> warnings) {
		List<String> services = entries.stream().filter(e -> e.startsWith(SERVICES)).map(e -> e.substring(SERVICES.length())).toList();
		List<String> natives = entries.stream().filter(e -> e.endsWith(".so")).toList();
		List<String> resources = entries.stream().filter(LibraryCheck::isResource).toList();
		List<String> unpackaged = entries.stream().filter(e -> e.endsWith(".class") && e.indexOf('/') < 0).toList();
		warnIfAny(warnings, services, lib + " registers ServiceLoader services, which are not shipped; ServiceLoader finds none of them");
		warnIfAny(warnings, natives, lib + " contains native libraries, which are not shipped");
		warnIfAny(warnings, resources, lib + " contains resource files, which are not shipped; getResource finds none of them");
		warnIfAny(warnings, unpackaged, lib + " has classes without a package, which cannot be relocated and may clash with other bundles");
	}

	/** Classes {@code source} references that {@code exists} does not know, as one warning. */
	public static List<String> checkMissing(String source, Map<String, byte[]> classes, Predicate<String> exists) {
		Set<String> missing = new TreeSet<>();
		classes.values().forEach(bytes -> forEachRef(bytes, name -> {
			if (!exists.test(name)) missing.add(name.replace('/', '.'));
		}));
		List<String> warnings = new ArrayList<>();
		warnIfAny(warnings, List.copyOf(missing), source + " references classes that exist neither in the extension, Android nor"
				+ " YouTube; fine if they are optional, else code using them fails at runtime");
		return warnings;
	}

	/** Transforms run in the patcher, which has the Kotlin stdlib but none of the project's dependencies. */
	public static List<String> checkTransforms(Map<String, byte[]> transforms, Set<String> libraryClasses) {
		List<String> warnings = new ArrayList<>();
		transforms.forEach((name, bytes) -> {
			Set<String> used = new TreeSet<>();
			forEachRef(bytes, ref -> {
				if (libraryClasses.contains(ref) && !ref.startsWith("kotlin/")) used.add(ref.replace('/', '.'));
			});
			warnIfAny(warnings, List.copyOf(used), "Resource transform " + name.replace('/', '.')
					+ " uses runtime dependencies, which are not available while patching");
		});
		return warnings;
	}

	/** Class names of a platform jar; without one (tests), the running JDK's plus all of {@code android/}. */
	public static Predicate<String> platform(Path androidJar) {
		if (androidJar == null) {
			return name -> name.startsWith("android/") || ClassLoader.getSystemResource(name + ".class") != null;
		}
		Set<String> names = new HashSet<>();
		for (String entry : entries(androidJar)) {
			if (entry.endsWith(".class")) names.add(entry.substring(0, entry.length() - ".class".length()));
		}
		return names::contains;
	}

	private static void forEachRef(byte[] bytes, Consumer<String> consumer) {
		ClassNode node = new ClassNode();
		new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		ReferenceChecker.forEachClassRef(node, consumer);
	}

	private static boolean isResource(String entry) {
		if (entry.startsWith("META-INF/") || NOT_RESOURCES.stream().anyMatch(entry::endsWith)) return false;
		String file = entry.substring(entry.lastIndexOf('/') + 1).toUpperCase(Locale.ROOT);
		return LEGAL_FILES.stream().noneMatch(file::startsWith);
	}

	private static void warnIfAny(List<String> warnings, List<String> items, String message) {
		if (items.isEmpty()) return;
		String shown = String.join(", ", items.subList(0, Math.min(EXAMPLES, items.size())));
		warnings.add(message + ": " + shown + (items.size() > EXAMPLES ? " and " + (items.size() - EXAMPLES) + " more" : ""));
	}

	/** Entry names of a jar, or file paths relative to a folder. */
	private static List<String> entries(Path root) {
		try {
			if (Files.isDirectory(root)) {
				try (Stream<Path> walk = Files.walk(root)) {
					return walk.filter(Files::isRegularFile).map(p -> root.relativize(p).toString().replace('\\', '/')).sorted().toList();
				}
			}
			try (ZipFile zip = new ZipFile(root.toFile())) {
				return zip.stream().map(ZipEntry::getName).filter(n -> !n.endsWith("/")).sorted().toList();
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read " + root, e);
		}
	}
}
