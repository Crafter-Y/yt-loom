package ytloom.build.apk;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedClassDef;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import org.objectweb.asm.Type;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Every class of an APK's {@code classes*.dex}, in internal names, with member lookup through the hierarchy. */
public final class ApkIndex {
	private static final String OBJECT = "java/lang/Object";
	private static final Set<String> OBJECT_METHODS = objectMethods();

	private final Map<String, ClassInfo> classes;
	private final Map<String, DexBackedClassDef> defs;

	private ApkIndex(Map<String, ClassInfo> classes, Map<String, DexBackedClassDef> defs) {
		this.classes = classes;
		this.defs = defs;
	}

	public static ApkIndex read(Path apk) {
		Map<String, ClassInfo> classes = new HashMap<>();
		Map<String, DexBackedClassDef> defs = new HashMap<>();
		try (ZipFile zip = new ZipFile(apk.toFile())) {
			for (ZipEntry entry : Collections.list(zip.entries())) {
				if (!entry.getName().matches("classes\\d*\\.dex")) continue;
				DexBackedDexFile dex;
				// fromInputStream exists in both dexlib2 3.0.9 and Morphe's fork; the byte[] constructor does not.
				try (var in = new BufferedInputStream(zip.getInputStream(entry))) {
					dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), in);
				}
				for (DexBackedClassDef def : dex.getClasses()) {
					ClassInfo info = toInfo(def);
					if (classes.putIfAbsent(info.name(), info) == null) defs.put(info.name(), def);
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read " + apk, e);
		}
		return new ApkIndex(classes, defs);
	}

	public Optional<ClassInfo> cls(String internalName) {
		return Optional.ofNullable(classes.get(internalName));
	}

	/** The dex method {@code owner} declares, with its code. */
	public Optional<Method> dexMethod(String owner, String name, String desc) {
		DexBackedClassDef def = defs.get(owner);
		if (def == null) return Optional.empty();
		for (Method m : def.getMethods()) {
			if (m.getName().equals(name) && ("(" + String.join("", m.getParameterTypes()) + ")" + m.getReturnType()).equals(desc)) {
				return Optional.of(m);
			}
		}
		return Optional.empty();
	}

	public Set<String> classNames() {
		return classes.keySet();
	}

	public Resolution resolveMethod(String owner, String name, String desc) {
		return resolve(owner, name + desc, true);
	}

	public Resolution resolveField(String owner, String name, String desc) {
		return resolve(owner, name + ":" + desc, false);
	}

	/**
	 * {@code owner} first, then its superclasses and interfaces breadth-first. Classes outside the APK (the Android
	 * platform, or missing) are listed but not expanded.
	 */
	public List<String> ancestors(String owner) {
		List<String> order = new ArrayList<>();
		Deque<String> queue = new ArrayDeque<>(List.of(owner));
		Set<String> seen = new HashSet<>();
		while (!queue.isEmpty()) {
			String current = queue.poll();
			if (!seen.add(current)) continue;
			order.add(current);
			ClassInfo info = classes.get(current);
			if (info == null) continue;
			if (info.superName() != null) queue.add(info.superName());
			queue.addAll(info.interfaces());
		}
		return order;
	}

	/**
	 * The first of {@link #ancestors} declaring the member. A class outside the APK may hold it (Android platform),
	 * except {@code java/lang/Object}, whose members are known.
	 */
	private Resolution resolve(String owner, String key, boolean method) {
		boolean platform = false;
		for (String current : ancestors(owner)) {
			ClassInfo info = classes.get(current);
			if (info == null) {
				if (!current.equals(OBJECT) || (method && OBJECT_METHODS.contains(key))) platform = true;
				continue;
			}
			MemberInfo member = (method ? info.methods() : info.fields()).get(key);
			if (member != null) return Resolution.found(member);
		}
		return platform ? Resolution.PLATFORM : Resolution.MISSING;
	}

	static String internal(String dexType) {
		return dexType.substring(1, dexType.length() - 1);
	}

	private static ClassInfo toInfo(DexBackedClassDef def) {
		String name = internal(def.getType());
		Map<String, MemberInfo> methods = new LinkedHashMap<>();
		for (Method m : def.getMethods()) {
			String desc = "(" + String.join("", m.getParameterTypes()) + ")" + m.getReturnType();
			methods.put(m.getName() + desc, new MemberInfo(name, m.getName(), desc, m.getAccessFlags()));
		}
		Map<String, MemberInfo> fields = new LinkedHashMap<>();
		for (Field f : def.getFields()) {
			fields.put(f.getName() + ":" + f.getType(), new MemberInfo(name, f.getName(), f.getType(), f.getAccessFlags()));
		}
		String superName = def.getSuperclass() == null ? null : internal(def.getSuperclass());
		List<String> interfaces = def.getInterfaces().stream().map(ApkIndex::internal).toList();
		return new ClassInfo(name, def.getAccessFlags(), superName, interfaces, Map.copyOf(methods), Map.copyOf(fields));
	}

	private static Set<String> objectMethods() {
		Set<String> keys = new HashSet<>();
		for (java.lang.reflect.Method m : Object.class.getDeclaredMethods()) {
			if (!Modifier.isPrivate(m.getModifiers())) keys.add(m.getName() + Type.getMethodDescriptor(m));
		}
		keys.add("<init>()V");
		return Set.copyOf(keys);
	}
}
