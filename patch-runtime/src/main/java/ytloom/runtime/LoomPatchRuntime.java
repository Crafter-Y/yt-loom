package ytloom.runtime;

import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableField;
import ytloom.runtime.data.AccessEntry;
import ytloom.runtime.data.AccessorNames;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.FieldEntry;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.data.LoomDataCodec;
import ytloom.runtime.data.OptionEntry;
import ytloom.runtime.data.PatchEntry;
import ytloom.runtime.data.VersionData;
import ytloom.runtime.dex.AccessorGenerator;
import ytloom.runtime.data.InterfaceEntry;
import ytloom.runtime.data.WrapNames;
import ytloom.runtime.dex.InjectApplier;
import ytloom.runtime.dex.MethodWrapper;
import ytloom.runtime.dex.OptionWriter;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The patcher-independent half of a yt-loom bundle at patch time: reads the bundle's data, detects the APK's
 * version, widens access, adds fields and injects bridge calls through a {@link PatcherAdapter}.
 */
public final class LoomPatchRuntime {
	private static final int WIDEN_CLEAR = AccessFlags.PRIVATE.getValue() | AccessFlags.PROTECTED.getValue();

	private final ClassLoader resources;
	private final String prefixId;
	private Catalog catalog;
	private final Map<String, VersionData> versions = new HashMap<>();
	private final Map<String, List<ClassDef>> extensions = new HashMap<>();

	public LoomPatchRuntime(ClassLoader resources, String prefixId) {
		this.resources = resources;
		this.prefixId = prefixId;
	}

	public String prefixId() {
		return prefixId;
	}

	public synchronized Catalog catalog() {
		if (catalog == null) {
			// The patchers load every bundle through one class loader: a second bundle with this id would be shadowed
			// by the first (same class and resource names), so its patches would silently be the first one's.
			int bundles = count(LoomDataCodec.catalogPath(prefixId));
			if (bundles > 1) {
				throw new LoomPatchException(bundles + " patch bundles use the yt-loom id \"" + prefixId + "\" (project group and"
						+ " name); they would shadow each other. Give one of the projects another group or name.");
			}
			try (Reader reader = reader(LoomDataCodec.catalogPath(prefixId))) {
				catalog = LoomDataCodec.readCatalog(reader);
			} catch (IOException e) {
				throw new LoomPatchException("Could not read the yt-loom catalog of bundle " + prefixId, e);
			}
		}
		return catalog;
	}

	public synchronized VersionData versionData(String version) {
		VersionData data = versions.get(version);
		if (data == null) {
			try (Reader reader = reader(LoomDataCodec.versionPath(prefixId, version))) {
				data = LoomDataCodec.readVersion(reader);
			} catch (IOException e) {
				throw new LoomPatchException("Could not read the yt-loom data for YouTube " + version, e);
			}
			versions.put(version, data);
		}
		return data;
	}

	public InputStream extensionDex(String version) {
		InputStream in = resources.getResourceAsStream(LoomDataCodec.extensionDexPath(prefixId, version));
		if (in == null) {
			throw new LoomPatchException("The bundle has no extension for YouTube " + version + " ("
					+ LoomDataCodec.extensionDexPath(prefixId, version) + ")");
		}
		return in;
	}

	public synchronized List<ClassDef> extensionClasses(String version) {
		List<ClassDef> classes = extensions.get(version);
		if (classes == null) {
			// fromInputStream exists in both dexlib2 3.0.9 and Morphe's fork; the byte[] constructor does not.
			try (InputStream in = new BufferedInputStream(extensionDex(version))) {
				classes = new ArrayList<>(DexBackedDexFile.fromInputStream(Opcodes.forApi(26), in).getClasses());
			} catch (IOException e) {
				throw new LoomPatchException("Could not read the extension for YouTube " + version, e);
			}
			extensions.put(version, classes);
		}
		return classes;
	}

	/**
	 * Which configured version the APK is. With a hint (the patcher's own idea of the version), the hint must be
	 * configured and its fingerprint must match; without one, exactly one version's fingerprint must match.
	 */
	public String detect(PatcherAdapter adapter, String versionHint) {
		List<String> configured = catalog().versions();
		if (versionHint != null) {
			if (!configured.contains(versionHint)) {
				throw new LoomPatchException("This patch bundle supports YouTube " + String.join(", ", configured)
						+ ", but the APK is YouTube " + versionHint);
			}
			String missing = missingSignature(adapter, versionHint);
			if (missing != null) {
				List<String> matching = matching(adapter);
				throw new LoomPatchException("The APK says it is YouTube " + versionHint + ", but it lacks " + missing
						+ " of that version" + (matching.isEmpty() ? "" : "; it looks like YouTube " + String.join(", ", matching)));
			}
			return versionHint;
		}
		List<String> matching = matching(adapter);
		if (matching.size() == 1) return matching.get(0);
		if (matching.isEmpty()) {
			throw new LoomPatchException("The APK is none of the YouTube versions this patch bundle supports: " + String.join(", ", configured));
		}
		throw new LoomPatchException("The APK matches several YouTube versions of this patch bundle: " + String.join(", ", matching));
	}

	private List<String> matching(PatcherAdapter adapter) {
		List<String> matching = new ArrayList<>();
		for (String v : catalog().versions()) {
			if (missingSignature(adapter, v) == null) matching.add(v);
		}
		return matching;
	}

	/** The first fingerprint signature of {@code version} the APK lacks, or null if all are present. */
	private String missingSignature(PatcherAdapter adapter, String version) {
		for (String signature : versionData(version).fingerprint()) {
			int arrow = signature.indexOf("->");
			int paren = signature.indexOf('(', arrow);
			ClassDef cls = adapter.findClass(signature.substring(0, arrow));
			if (cls == null || findMethod(cls, signature.substring(arrow + 2, paren), signature.substring(paren)) == null) {
				return signature;
			}
		}
		return null;
	}

	/** Fails if an extension class already exists in the APK, e.g. because another bundle ships it too. */
	public void checkNoConflicts(PatcherAdapter adapter, String version) {
		for (ClassDef cls : extensionClasses(version)) {
			if (adapter.findClass(cls.getType()) != null) {
				throw new LoomPatchException("Class " + cls.getType() + " of this yt-loom bundle already exists in the APK (YouTube "
						+ version + "); another patch bundle probably ships it too");
			}
		}
	}

	/**
	 * Makes every listed class and member public, and non-final where we extend or override it; a {@code CALL} entry
	 * gets an accessor instead, so its method keeps its access.
	 */
	public void applyCore(PatcherAdapter adapter, String version) {
		for (AccessEntry entry : versionData(version).access()) {
			ClassDef cls = adapter.findClass(entry.owner());
			if (cls == null) throw new LoomPatchException("YouTube " + version + " has no class " + entry.owner() + " (access list)");
			switch (entry.kind()) {
				case CLASS:
					adapter.setClassAccess(entry.owner(), widen(cls.getAccessFlags(), entry.nonFinal()));
					break;
				case FIELD: {
					Field field = findField(cls, entry.name(), entry.desc());
					if (field == null) throw missing(version, entry.owner(), entry.name() + ":" + entry.desc());
					adapter.setFieldAccess(entry.owner(), entry.name(), entry.desc(), widen(field.getAccessFlags(), entry.nonFinal()));
					break;
				}
				case METHOD:
					adapter.setMethodAccess(entry.owner(), entry.name(), entry.desc(),
							widen(requireMethod(cls, entry, version).getAccessFlags(), entry.nonFinal()));
					break;
				case CALL:
					adapter.addMethod(entry.owner(), AccessorGenerator.generate(cls, requireMethod(cls, entry, version),
							AccessorNames.of(prefixId, entry.name(), entry.desc())));
					break;
				default:
					throw new IllegalStateException(entry.kind().toString());
			}
		}
	}

	/** Adds the patch's fields and injects its bridge calls, for {@code version} only, with the options at their defaults. */
	public void applyPatch(PatcherAdapter adapter, String version, String patchId) {
		applyPatch(adapter, version, patchId, Map.of());
	}

	/** As {@link #applyPatch(PatcherAdapter, String, String)}; injects gated by {@code @IfOption} follow {@code values}. */
	public void applyPatch(PatcherAdapter adapter, String version, String patchId, Map<String, Object> values) {
		VersionData data = versionData(version);
		for (FieldEntry f : data.fields()) {
			if (!f.patchId().equals(patchId)) continue;
			if (adapter.findClass(f.owner()) == null) throw new LoomPatchException("YouTube " + version + " has no class " + f.owner());
			int flags = AccessFlags.PUBLIC.getValue() | AccessFlags.VOLATILE.getValue() | (f.isStatic() ? AccessFlags.STATIC.getValue() : 0);
			adapter.addField(f.owner(), new ImmutableField(f.owner(), f.name(), f.type(), flags, null, null, null));
		}
		for (InterfaceEntry i : data.interfaces()) {
			if (!i.patchId().equals(patchId)) continue;
			if (adapter.findClass(i.owner()) == null) throw new LoomPatchException("YouTube " + version + " has no class " + i.owner());
			adapter.addInterface(i.owner(), i.iface());
		}
		// Overwrites replace whole bodies, so they go first, as Mixin merges them before running injectors.
		List<InjectEntry> injects = new ArrayList<>();
		for (InjectEntry inject : data.injects()) if (inject.patchId().equals(patchId) && inject.kind().equals("OVERWRITE")) injects.add(inject);
		for (InjectEntry inject : data.injects()) if (inject.patchId().equals(patchId) && !inject.kind().equals("OVERWRITE")) injects.add(inject);
		for (InjectEntry inject : injects) {
			if (inject.ifOption() != null && !enabled(patchId, inject.ifOption(), values)) continue;
			ClassDef cls = adapter.findClass(inject.owner());
			if (cls == null) throw new LoomPatchException("YouTube " + version + " has no class " + inject.owner() + " (inject target)");
			if (inject.kind().equals("ADD")) {
				add(adapter, cls, inject);
				continue;
			}
			Method target = findMethod(cls, inject.name(), inject.desc());
			if (target == null || target.getImplementation() == null) throw missing(version, inject.owner(), inject.name() + inject.desc());
			MethodReference bridge = InjectApplier.bridge(inject);
			switch (inject.kind()) {
				case "OVERWRITE":
					adapter.replaceMethod(inject.owner(), target, MethodWrapper.overwrite(target, bridge));
					break;
				case "WRAP_METHOD": {
					String bridgeOwner = inject.bridgeOwner().substring(1, inject.bridgeOwner().length() - 1);
					List<Method> wrapped = MethodWrapper.wrap(target, bridge, WrapNames.original(prefixId, bridgeOwner, inject.bridgeName()));
					adapter.replaceMethod(inject.owner(), target, wrapped.get(0));
					adapter.addMethod(inject.owner(), wrapped.get(1));
					break;
				}
				default:
					adapter.replaceMethod(inject.owner(), target, InjectApplier.apply(target, inject));
			}
		}
	}

	private boolean enabled(String patchId, String key, Map<String, Object> values) {
		for (OptionEntry option : patch(patchId).options()) {
			if (!option.key().equals(key)) continue;
			Object value = values.containsKey(key) ? option.coerce(values.get(key)) : option.defaultValue();
			return Boolean.TRUE.equals(value);
		}
		throw new LoomPatchException("Patch " + patchId + " has no option " + key);
	}

	/** Adds an {@code @Add} method and, when its handler calls super, the method that makes that call. */
	private void add(PatcherAdapter adapter, ClassDef cls, InjectEntry inject) {
		Method added = MethodWrapper.added(inject.owner(), inject.name(), inject.desc(), InjectApplier.bridge(inject));
		if (!adapter.addMethod(inject.owner(), added)) {
			throw new LoomPatchException(inject.owner() + " already has " + inject.name() + inject.desc() + ", which a mixin adds");
		}
		if (inject.argIndex() != 1) return;
		String bridgeOwner = inject.bridgeOwner().substring(1, inject.bridgeOwner().length() - 1);
		adapter.addMethod(inject.owner(), MethodWrapper.superCall(cls, inject.name(), inject.desc(),
				WrapNames.superCall(prefixId, bridgeOwner, inject.bridgeName())));
	}

	/**
	 * Writes the patch's option values into the extension: each option class's static initializer assigns them after
	 * the defaults. Options of patches that are not applied keep their defaults.
	 *
	 * @param values key → value as the patcher holds it; a missing key keeps the default
	 */
	public void applyOptions(PatcherAdapter adapter, String patchId, Map<String, Object> values) {
		Map<String, Map<OptionEntry, Object>> byOwner = new LinkedHashMap<>();
		for (OptionEntry option : patch(patchId).options()) {
			Object value = values.containsKey(option.key()) ? option.coerce(values.get(option.key())) : option.defaultValue();
			byOwner.computeIfAbsent("L" + option.owner() + ";", k -> new LinkedHashMap<>()).put(option, value);
		}
		byOwner.forEach((type, assignments) -> {
			ClassDef cls = adapter.findClass(type);
			if (cls == null) throw new LoomPatchException("The extension class " + type + " with options is missing from the APK");
			Method clinit = OptionWriter.clinit(cls, assignments);
			Method old = null;
			for (Method m : cls.getMethods()) {
				if (m.getName().equals("<clinit>")) old = m;
			}
			if (old != null) adapter.replaceMethod(type, old, clinit);
			else adapter.addMethod(type, clinit);
		});
	}

	private PatchEntry patch(String patchId) {
		for (PatchEntry p : catalog().patches()) {
			if (p.id().equals(patchId)) return p;
		}
		throw new LoomPatchException("Bundle " + prefixId + " has no patch " + patchId);
	}

	private static int widen(int flags, boolean nonFinal) {
		int widened = (flags & ~WIDEN_CLEAR) | AccessFlags.PUBLIC.getValue();
		return nonFinal ? widened & ~AccessFlags.FINAL.getValue() : widened;
	}

	private static Method requireMethod(ClassDef cls, AccessEntry entry, String version) {
		Method method = findMethod(cls, entry.name(), entry.desc());
		if (method == null) throw missing(version, entry.owner(), entry.name() + entry.desc());
		return method;
	}

	private static LoomPatchException missing(String version, String owner, String member) {
		return new LoomPatchException("YouTube " + version + " has no member " + owner + "->" + member);
	}

	static Method findMethod(ClassDef cls, String name, String descWithReturn) {
		for (Method m : cls.getMethods()) {
			if (m.getName().equals(name) && desc(m).equals(descWithReturn)) return m;
		}
		return null;
	}

	static Field findField(ClassDef cls, String name, String type) {
		for (Field f : cls.getFields()) {
			if (f.getName().equals(name) && f.getType().equals(type)) return f;
		}
		return null;
	}

	static String desc(Method m) {
		StringBuilder desc = new StringBuilder("(");
		for (CharSequence p : m.getParameterTypes()) desc.append(p);
		return desc.append(')').append(m.getReturnType()).toString();
	}

	private int count(String path) {
		try {
			int count = 0;
			for (Enumeration<URL> urls = resources.getResources(path); urls.hasMoreElements(); urls.nextElement()) count++;
			return count;
		} catch (IOException e) {
			throw new LoomPatchException("Could not look up " + path, e);
		}
	}

	private Reader reader(String path) throws IOException {
		InputStream in = resources.getResourceAsStream(path);
		if (in == null) throw new IOException("missing " + path);
		return new InputStreamReader(in, StandardCharsets.UTF_8);
	}
}
