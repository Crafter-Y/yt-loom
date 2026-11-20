package ytloom.build;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import ytloom.build.apk.ApkIndex;
import ytloom.build.dex.Dexer;
import ytloom.build.ext.AccessCollector;
import ytloom.build.ext.AccessorRewriter;
import ytloom.build.ext.BridgeGenerator;
import ytloom.build.ext.BridgeMethod;
import ytloom.build.ext.ExtensionRemapper;
import ytloom.build.ext.FieldNames;
import ytloom.build.ext.HandlerAccess;
import ytloom.build.ext.ProjectPrefix;
import ytloom.build.ext.ReferenceChecker;
import ytloom.build.ext.Relocator;
import ytloom.build.fingerprint.FingerprintGenerator;
import ytloom.build.mappings.VersionMappings;
import ytloom.build.model.InjectDecl;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.ModelReader;
import ytloom.build.model.ProjectModel;
import ytloom.build.model.TransformDecl;
import ytloom.build.plan.PatchPlan;
import ytloom.build.plan.PatchPlanner;
import ytloom.build.plan.PlannedPatch;
import ytloom.build.res.Aapt2;
import ytloom.build.res.ApkResources;
import ytloom.build.res.ProjectResources;
import ytloom.build.res.ResourceCheck;
import ytloom.build.res.ResourceScanner;
import ytloom.build.res.TransformChecker;
import ytloom.build.resolve.Problems;
import ytloom.build.resolve.ResolvedInject;
import ytloom.build.resolve.TargetResolver;
import ytloom.runtime.data.AccessEntry;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.FieldEntry;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.data.LoomDataCodec;
import ytloom.runtime.data.PatchEntry;
import ytloom.runtime.data.ResourceIndex;
import ytloom.runtime.data.VersionData;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Build pipeline steps 1-6: read the model, plan patches, and per version resolve targets, generate bridges,
 * relocate, check references, remap, collect access, dex, and write the patch-time data. Also checks and packages
 * the project's resources and resource transforms; transforms are patch code and stay out of the extension.
 */
public final class LoomDataBuilder {
	/** Folder of the data dir holding transform class files; the bundle ships them as classes, not as data. */
	public static final String TRANSFORMS_DIR = "transforms/";

	private LoomDataBuilder() {
	}

	private record VersionOutput(VersionData data, byte[] dex) {
	}

	/** @return warnings, e.g. resource names without the project prefix */
	public static List<String> build(LoomBuildInput input, Path outDir) {
		ProjectModel model = ModelReader.read(input.classRoots());
		PatchPlan plan = PatchPlanner.plan(model, input.projectName(), input.projectDescription());
		Map<String, String> patchOfMixin = new HashMap<>();
		for (PlannedPatch p : plan.patches()) p.mixins().forEach(m -> patchOfMixin.put(m, p.id()));

		Problems general = new Problems();
		Map<String, List<String>> versionsOfMixin = new HashMap<>();
		for (MixinDecl mixin : model.mixins()) {
			Set<String> applies = new LinkedHashSet<>();
			for (InjectDecl inject : mixin.injects()) {
				applies.addAll(TargetResolver.effectiveVersions(mixin, inject, input.versions(), general));
			}
			versionsOfMixin.put(mixin.className(), input.versions().stream().filter(applies::contains).toList());
		}

		Map<String, byte[]> projectClasses = readClasses(input.classRoots());
		for (TransformDecl t : model.transforms()) TransformChecker.check(t.className(), projectClasses, general);
		Map<String, byte[]> transformClasses = new TreeMap<>();
		for (TransformDecl t : model.transforms()) {
			projectClasses.forEach((name, bytes) -> {
				if (name.equals(t.className()) || name.startsWith(t.className() + "$")) transformClasses.put(name, bytes);
			});
		}
		projectClasses.keySet().removeAll(transformClasses.keySet());

		List<String> warnings = new ArrayList<>();
		ProjectResources resources = input.resDir() == null ? new ProjectResources(List.of(), List.of())
				: ResourceScanner.scan(input.resDir());
		if (!resources.isEmpty()) {
			Map<String, ApkResources> apkResources = new LinkedHashMap<>();
			for (String v : input.versions()) {
				Path apk = input.apks().get(v);
				apkResources.put(v, ApkResources.read(input.aapt2(), apk, input.resourceCacheDir().resolve(md5(apk) + ".txt")));
			}
			ResourceCheck.check(resources, apkResources, input.resourcePrefix(), general, warnings);
			general.addAll(Aapt2.check(input.aapt2(), input.resDir(), resources));
		}

		Set<String> mixinNames = new TreeSet<>(versionsOfMixin.keySet());
		projectClasses.replaceAll((name, bytes) -> mixinNames.contains(name) ? HandlerAccess.open(bytes) : bytes);
		Map<String, byte[]> apiClasses = new TreeMap<>(readClasses(List.of(input.apiJar())));
		apiClasses.values().removeIf(LoomDataBuilder::isAnnotation);
		apiClasses.keySet().removeIf(name -> name.startsWith("ytloom/api/res/"));
		Map<String, byte[]> libClasses = readClasses(input.runtimeJars());
		Map<String, String> relocation = relocation(input, libClasses.keySet());
		Set<String> namedJarClasses = readClasses(List.of(input.namedJar())).keySet();

		Map<String, ApkIndex> apks = new LinkedHashMap<>();
		for (String v : input.versions()) apks.put(v, ApkIndex.read(input.apks().get(v)));
		Map<String, List<String>> fingerprints;
		try {
			fingerprints = FingerprintGenerator.generate(apks);
		} catch (LoomBuildException e) {
			general.addAll(e.problems());
			fingerprints = Map.of();
		}

		Map<String, Problems> problemsByVersion = new LinkedHashMap<>();
		Map<String, VersionOutput> outputs = new LinkedHashMap<>();
		for (String v : input.versions()) {
			Problems problems = new Problems();
			problemsByVersion.put(v, problems);
			VersionOutput out = buildVersion(input, v, apks.get(v), model, patchOfMixin, projectClasses, apiClasses, libClasses,
					relocation, namedJarClasses, fingerprints.getOrDefault(v, List.of()), problems);
			if (out != null) outputs.put(v, out);
		}

		List<String> report = new ArrayList<>(general.list());
		problemsByVersion.forEach((v, problems) -> {
			if (problems.isEmpty()) return;
			report.add("In " + v + ":");
			problems.list().forEach(p -> report.add("  " + p));
		});
		if (!report.isEmpty()) throw new LoomBuildException(report);

		List<PatchEntry> patches = new ArrayList<>();
		for (PlannedPatch p : plan.patches()) {
			Set<String> versions = new LinkedHashSet<>();
			boolean hasInjects = false;
			for (String mixin : p.mixins()) {
				MixinDecl decl = model.mixins().stream().filter(m -> m.className().equals(mixin)).findFirst().orElseThrow();
				if (!decl.injects().isEmpty()) hasInjects = true;
				versions.addAll(versionsOfMixin.get(mixin));
			}
			List<String> listed = hasInjects ? input.versions().stream().filter(versions::contains).toList() : input.versions();
			List<String> transforms = p.transforms().stream().map(t -> transformName(input.prefix(), t)).toList();
			patches.add(new PatchEntry(p.id(), p.name(), p.description(), p.dependsOn(), listed, transforms));
		}
		String prefixId = input.prefix().id();
		write(outDir, prefixId, new Catalog(prefixId, input.projectName(), input.versions(), patches, !resources.isEmpty()), outputs);
		writeResources(outDir, prefixId, input.resDir(), resources);
		Map<String, String> transformRelocation = new LinkedHashMap<>();
		model.transforms().forEach(t -> transformRelocation.put(t.className(), transformName(input.prefix(), t.className())));
		writeTransforms(outDir, Relocator.relocate(transformClasses, transformRelocation));
		return warnings;
	}

	/** Copies {@code resDir} verbatim under the resource root and writes the index. */
	private static void writeResources(Path outDir, String prefixId, Path resDir, ProjectResources resources) {
		if (resources.isEmpty()) return;
		try {
			Path root = outDir.resolve(LoomDataCodec.resRoot(prefixId));
			Set<String> files = new LinkedHashSet<>();
			Set<String> values = new LinkedHashSet<>();
			resources.files().forEach(f -> files.add(f.path()));
			resources.values().forEach(v -> values.add(v.path()));
			for (String path : files) copy(resDir, path, root);
			for (String path : values) copy(resDir, path, root);
			try (Writer w = Files.newBufferedWriter(outDir.resolve(LoomDataCodec.resourceIndexPath(prefixId)))) {
				LoomDataCodec.writeResourceIndex(new ResourceIndex(new ArrayList<>(files), new ArrayList<>(values)), w);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not write resources to " + outDir, e);
		}
	}

	/** @param path {@code res/<dir>/<file>} */
	private static void copy(Path resDir, String path, Path root) throws IOException {
		Path target = root.resolve(path);
		Files.createDirectories(target.getParent());
		Files.copy(resDir.resolve(path.substring("res/".length())), target);
	}

	/**
	 * A transform's name in the bundle: under the project package, as all patch code, so two bundles with the same
	 * transform class never clash. Its nested classes move with it.
	 */
	private static String transformName(ProjectPrefix prefix, String transform) {
		return prefix.pkg() + "/t/" + transform;
	}

	/** Transform class files, for the bundle's patch code. */
	private static void writeTransforms(Path outDir, Map<String, byte[]> transformClasses) {
		try {
			for (Map.Entry<String, byte[]> e : transformClasses.entrySet()) {
				Path file = outDir.resolve(TRANSFORMS_DIR + e.getKey() + ".class");
				Files.createDirectories(file.getParent());
				Files.write(file, e.getValue());
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not write transforms to " + outDir, e);
		}
	}

	private static String md5(Path file) {
		try (InputStream in = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("MD5"))) {
			in.transferTo(OutputStream.nullOutputStream());
			return HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static VersionOutput buildVersion(LoomBuildInput input, String v, ApkIndex apk, ProjectModel model,
			Map<String, String> patchOfMixin, Map<String, byte[]> projectClasses, Map<String, byte[]> apiClasses,
			Map<String, byte[]> libClasses, Map<String, String> relocation, Set<String> namedJarClasses, List<String> fingerprint,
			Problems problems) {
		VersionMappings mappings = VersionMappings.load(v, input.namedV2(), input.snapshots().get(v));

		Map<String, byte[]> named = new TreeMap<>(projectClasses);
		List<BridgeMethod> bridges = new ArrayList<>();
		for (MixinDecl mixin : model.mixins()) {
			List<ResolvedInject> injects = TargetResolver.resolve(mixin, v, mappings, apk, problems);
			if (injects.isEmpty()) continue;
			named.put(BridgeGenerator.bridgeName(mixin.className()),
					BridgeGenerator.generate(mixin.className(), injects, input.prefix(), bridges));
		}
		named.putAll(apiClasses);
		named.putAll(libClasses);
		Map<String, byte[]> relocated = Relocator.relocate(named, relocation);

		problems.addAll(ReferenceChecker.check(relocated, namedJarClasses, mappings, apk));
		if (!problems.isEmpty()) return null;

		Map<String, byte[]> remapped = ExtensionRemapper.remap(relocated, mappings, input.namedJar(), input.androidJar());
		AccessorRewriter.Result rewritten = AccessorRewriter.rewrite(remapped, apk, input.prefix().id());
		Map<String, byte[]> official = rewritten.classes();
		TreeSet<AccessEntry> accessSet = new TreeSet<>(AccessCollector.collect(official, apk));
		accessSet.addAll(rewritten.calls());
		List<AccessEntry> access = new ArrayList<>(accessSet);
		byte[] dex = Dexer.dex(official, input.androidJar());

		String callbackPrefix = "L" + input.prefix().pkg() + "/api/";
		Set<FieldEntry> fields = new LinkedHashSet<>();
		List<InjectEntry> injects = new ArrayList<>();
		for (BridgeMethod bridge : bridges) {
			ResolvedInject r = bridge.inject();
			String patchId = patchOfMixin.get(r.mixin());
			String owner = "L" + r.officialOwner() + ";";
			fields.add(new FieldEntry(patchId, owner, FieldNames.mixinField(input.prefix(), r.mixin()), "L" + r.mixin() + ";", r.isStatic()));
			String bridgeDesc = mappings.officialDesc(bridge.namedDesc().replace("Lytloom/api/", callbackPrefix));
			String callbackType = Type.getMethodType(bridgeDesc).getReturnType().getDescriptor();
			injects.add(new InjectEntry(patchId, owner, r.officialName(), r.officialDesc(), r.isStatic(), r.cancellable(),
					"L" + bridge.owner() + ";", bridge.name(), bridgeDesc, callbackType));
		}
		return new VersionOutput(new VersionData(v, fingerprint, access, new ArrayList<>(fields), injects), dex);
	}

	/** {@code ytloom/api/} and every runtime-dependency package move under the project package. */
	private static Map<String, String> relocation(LoomBuildInput input, Set<String> libClasses) {
		Map<String, String> map = new LinkedHashMap<>();
		map.put("ytloom/api/", input.prefix().pkg() + "/api/");
		for (String cls : libClasses) {
			int slash = cls.lastIndexOf('/');
			String pkg = slash < 0 ? "" : cls.substring(0, slash + 1);
			if (pkg.isEmpty()) continue;
			map.putIfAbsent(pkg, input.prefix().pkg() + "/lib/" + pkg);
		}
		return map;
	}

	private static boolean isAnnotation(byte[] cls) {
		return (new ClassReader(cls).getAccess() & Opcodes.ACC_ANNOTATION) != 0;
	}

	static Map<String, byte[]> readClasses(List<Path> roots) {
		Map<String, byte[]> classes = new TreeMap<>();
		for (Path root : roots) {
			ModelReader.forEachClass(root, bytes -> classes.putIfAbsent(new ClassReader(bytes).getClassName(), bytes));
		}
		return classes;
	}

	private static void write(Path outDir, String prefixId, Catalog catalog, Map<String, VersionOutput> outputs) {
		try {
			Path catalogFile = outDir.resolve(LoomDataCodec.catalogPath(prefixId));
			Files.createDirectories(catalogFile.getParent());
			try (Writer w = Files.newBufferedWriter(catalogFile)) {
				LoomDataCodec.writeCatalog(catalog, w);
			}
			for (Map.Entry<String, VersionOutput> e : outputs.entrySet()) {
				Path versionFile = outDir.resolve(LoomDataCodec.versionPath(prefixId, e.getKey()));
				Files.createDirectories(versionFile.getParent());
				try (Writer w = Files.newBufferedWriter(versionFile)) {
					LoomDataCodec.writeVersion(e.getValue().data(), w);
				}
				Files.write(outDir.resolve(LoomDataCodec.extensionDexPath(prefixId, e.getKey())), e.getValue().dex());
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not write yt-loom data to " + outDir, e);
		}
	}
}
