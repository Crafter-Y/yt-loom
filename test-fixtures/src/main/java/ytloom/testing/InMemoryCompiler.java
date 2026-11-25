package ytloom.testing;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Compiles Java source strings in memory, for tests. */
public final class InMemoryCompiler {
	private InMemoryCompiler() {
	}

	/**
	 * @param sources binary class name ({@code com.example.Player}, or {@code a} in the default package) → source text
	 * @param classpath jars or folders the sources compile against
	 * @return internal name ({@code com/example/Player}) → class file, including nested classes
	 */
	public static Map<String, byte[]> compile(Map<String, String> sources, List<Path> classpath) {
		JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
		DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
		StandardJavaFileManager standard = compiler.getStandardFileManager(diagnostics, null, null);
		Map<String, ByteArrayOutputStream> outputs = new TreeMap<>();
		ForwardingJavaFileManager<StandardJavaFileManager> manager = new ForwardingJavaFileManager<>(standard) {
			@Override
			public JavaFileObject getJavaFileForOutput(Location location, String className, JavaFileObject.Kind kind,
					FileObject sibling) {
				return new SimpleJavaFileObject(URI.create("mem:///" + className.replace('.', '/') + ".class"), kind) {
					@Override
					public OutputStream openOutputStream() {
						ByteArrayOutputStream out = new ByteArrayOutputStream();
						outputs.put(className.replace('.', '/'), out);
						return out;
					}
				};
			}
		};
		List<JavaFileObject> units = new ArrayList<>();
		sources.forEach((name, text) -> units.add(new SimpleJavaFileObject(
				URI.create("string:///" + name.replace('.', '/') + ".java"), JavaFileObject.Kind.SOURCE) {
			@Override
			public CharSequence getCharContent(boolean ignoreEncodingErrors) {
				return text;
			}
		}));
		// Java 17, as the yt-loom plugin compiles projects: patchers load no newer patch code.
		List<String> options = new ArrayList<>(List.of("-g", "-proc:none", "-nowarn", "--release", "17"));
		if (!classpath.isEmpty()) {
			options.add("-classpath");
			options.add(classpath.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator)));
		}
		boolean ok = compiler.getTask(null, manager, diagnostics, options, null, units).call();
		if (!ok) {
			String errors = diagnostics.getDiagnostics().stream()
					.filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
					.map(d -> d.getSource().getName() + ":" + d.getLineNumber() + ": " + d.getMessage(null))
					.collect(Collectors.joining("\n"));
			throw new IllegalArgumentException("Compilation failed:\n" + errors);
		}
		Map<String, byte[]> classes = new TreeMap<>();
		outputs.forEach((name, out) -> classes.put(name, out.toByteArray()));
		return classes;
	}
}
