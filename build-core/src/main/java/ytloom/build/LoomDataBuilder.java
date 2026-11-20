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
import ytloom.build.ext.ReferenceChecker;
import ytloom.build.ext.Relocator;
import ytloom.build.fingerprint.FingerprintGenerator;
import ytloom.build.mappings.VersionMappings;
import ytloom.build.model.InjectDecl;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.ModelReader;
import ytloom.build.model.ProjectModel;
import ytloom.build.plan.PatchPlan;
import ytloom.build.plan.PatchPlanner;
import ytloom.build.plan.PlannedPatch;
import ytloom.build.resolve.Problems;
import ytloom.build.resolve.ResolvedInject;
import ytloom.build.resolve.TargetResolver;
import ytloom.runtime.data.AccessEntry;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.FieldEntry;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.data.LoomDataCodec;
import ytloom.runtime.data.PatchEntry;
import ytloom.runtime.data.VersionData;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
 * relocate, check references, remap, collect access, dex, and write the patch-time data.
 */
public final class LoomDataBuilder {
	private LoomDataBuilder() {
	}

	private record VersionOutput(VersionData data, byte[] dex) {
	}

	public static void build(LoomBuildInput input, Path outDir) {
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
		Set<String> mixinNames = new TreeSet<>(versionsOfMixin.keySet());
		projectClasses.replaceAll((name, bytes) -> mixinNames.contains(name) ? HandlerAccess.open(bytes) : bytes);
		Map<String, byte[]> apiClasses = new TreeMap<>(readClasses(List.of(input.apiJar())));
		apiClasses.values().removeIf(LoomDataBuilder::isAnnotation);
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
			patches.add(new PatchEntry(p.id(), p.name(), p.description(), p.dependsOn(), listed));
		}
		write(outDir, input.prefix().id(), new Catalog(input.prefix().id(), input.versions(), patches), outputs);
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
