package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.googlecode.d2j.dex.Dex2jar;
import ytloom.runtime.data.InjectEntry;
import ytloom.testing.FixtureApk;
import ytloom.testing.InMemoryCompiler;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.zip.ZipFile;

/**
 * Compiles a target class with D8, edits its dex methods, writes them with dexlib2 and loads them back through dex2jar.
 */
final class DexRoundTrip {
	final Map<String, Method> injected = new HashMap<>();
	final Map<String, Method> original = new HashMap<>();
	Class<?> loaded;

	private DexRoundTrip() {
	}

	/** @param injects target method name → inject (names are unique in the test targets) */
	static DexRoundTrip run(String source, Map<String, List<InjectEntry>> injects) throws Exception {
		return run(source, injects, cls -> List.of());
	}

	/** @param extra methods to add to the target class, made from its (unpatched) class def; each replaces a method of the same signature */
	static DexRoundTrip run(String source, Map<String, List<InjectEntry>> injects, Function<ClassDef, List<Method>> extra)
			throws Exception {
		return run(source, (name, m) -> {
			Method out = m;
			for (InjectEntry inject : injects.getOrDefault(name, List.of())) out = EntryInjector.inject(out, inject);
			return out;
		}, extra);
	}

	/** @param edits target method name → edit of its dex method */
	static DexRoundTrip edit(String source, Map<String, UnaryOperator<Method>> edits) throws Exception {
		return run(source, (name, m) -> edits.getOrDefault(name, UnaryOperator.identity()).apply(m), cls -> List.of());
	}

	private static DexRoundTrip run(String source, BiFunction<String, Method, Method> transform, Function<ClassDef, List<Method>> extra)
			throws Exception {
		DexRoundTrip trip = new DexRoundTrip();
		Path dir = Files.createDirectories(Path.of("build/dex-round-trip"));
		Path apk = FixtureApk.create(Files.createTempFile(dir, "target", ".apk"),
				InMemoryCompiler.compile(Map.of("t.Target", source), List.of()));
		byte[] dex;
		try (ZipFile zip = new ZipFile(apk.toFile())) {
			dex = zip.getInputStream(zip.getEntry("classes.dex")).readAllBytes();
		}
		DexPool pool = new DexPool(Opcodes.getDefault());
		for (ClassDef cls : new DexBackedDexFile(Opcodes.getDefault(), dex).getClasses()) {
			List<Method> methods = new ArrayList<>();
			for (Method m : cls.getMethods()) {
				trip.original.put(m.getName(), ImmutableMethod.of(m));
				Method out = transform.apply(m.getName(), ImmutableMethod.of(m));
				trip.injected.put(m.getName(), out);
				methods.add(out);
			}
			for (Method m : extra.apply(cls)) {
				methods.removeIf(existing -> existing.getName().equals(m.getName())
						&& String.join(",", existing.getParameterTypes()).equals(String.join(",", m.getParameterTypes())));
				methods.add(m);
			}
			pool.internClass(new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
					cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
		}
		Path outDex = Files.createTempFile(dir, "injected", ".dex");
		pool.writeTo(new FileDataStore(outDex.toFile()));
		Path jar = Files.createTempFile(dir, "injected", ".jar");
		Files.delete(jar);
		Dex2jar.from(Files.readAllBytes(outDex)).computeFrames(true).to(jar);
		ClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, DexRoundTrip.class.getClassLoader());
		trip.loaded = loader.loadClass("t.Target");
		return trip;
	}

	static InjectEntry entry(String name, String desc, boolean isStatic, boolean cancellable, String bridge, String bridgeDesc) {
		String callback = bridgeDesc.substring(bridgeDesc.indexOf(')') + 1);
		return new InjectEntry("p", "Lt/Target;", name, desc, isStatic, cancellable, Bridges.TYPE, bridge, bridgeDesc, callback);
	}
}
