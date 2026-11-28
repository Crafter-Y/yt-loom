package ytloom.build;

import com.android.tools.smali.dexlib2.iface.ClassDef;
import ytloom.runtime.LoomPatchRuntime;
import ytloom.runtime.data.PatchEntry;
import ytloom.testing.FakeAdapter;

import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** A project built with {@link LoomDataBuilder}, every patch applied to a fixture APK, loaded on the JVM. */
final class Patched {
	final ClassLoader loader;

	private Patched(ClassLoader loader) {
		this.loader = loader;
	}

	static Patched of(LoomBuildInput input, String version) throws Exception {
		return of(input, version, Map.of());
	}

	/** @param options patch id (or {@code *} for all) → option values, as a patcher passes them */
	static Patched of(LoomBuildInput input, String version, Map<String, Map<String, Object>> options) throws Exception {
		return of(List.of(input), version, options);
	}

	/** Several bundles applied one after the other to the same APK, as in one patching run. */
	static Patched of(List<LoomBuildInput> inputs, String version, Map<String, Map<String, Object>> options) throws Exception {
		FakeAdapter adapter = new FakeAdapter(inputs.get(0).apks().get(version));
		for (LoomBuildInput input : inputs) {
			Path out = Files.createTempDirectory(Files.createDirectories(Path.of("build/patched")), "data");
			LoomDataBuilder.build(input, out);
			LoomPatchRuntime runtime = new LoomPatchRuntime(new URLClassLoader(new URL[]{out.toUri().toURL()}, null), input.prefix().id());
			for (ClassDef cls : runtime.extensionClasses(version)) adapter.put(cls);
			runtime.applyCore(adapter, version);
			for (PatchEntry patch : runtime.catalog().patches()) {
				Map<String, Object> values = options.getOrDefault(patch.id(), options.getOrDefault("*", Map.of()));
				runtime.applyOptions(adapter, patch.id(), values);
				runtime.applyPatch(adapter, version, patch.id(), values);
			}
		}
		return new Patched(adapter.load(Patched.class.getClassLoader()));
	}

	Object create(String cls, Object... args) throws Exception {
		for (var ctor : loader.loadClass(cls).getConstructors()) {
			if (ctor.getParameterCount() == args.length) return ctor.newInstance(args);
		}
		throw new NoSuchMethodException(cls + ".<init>");
	}

	/** Calls the method named {@code name} with {@code args.length} parameters on {@code target} (a class name for statics). */
	Object call(Object target, String name, Object... args) throws Exception {
		Class<?> cls = target instanceof String s ? loader.loadClass(s) : target.getClass();
		for (Method m : cls.getMethods()) {
			if (m.getName().equals(name) && m.getParameterCount() == args.length) return m.invoke(target instanceof String ? null : target, args);
		}
		throw new NoSuchMethodException(cls.getName() + "." + name);
	}

	Object get(String cls, String field) throws Exception {
		return loader.loadClass(cls).getField(field).get(null);
	}
}
