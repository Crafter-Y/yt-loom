package ytloom.build;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import ytloom.build.apk.ApkIndex;
import ytloom.build.apk.MemberInfo;
import ytloom.build.dex.Dexer;
import ytloom.build.dex.LibraryRules;
import ytloom.build.ext.AccessCollector;
import ytloom.build.ext.AccessorRewriter;
import ytloom.build.ext.BridgeGenerator;
import ytloom.build.ext.BridgeMethod;
import ytloom.build.ext.ExtensionRemapper;
import ytloom.build.ext.FieldNames;
import ytloom.build.ext.HandlerAccess;
import ytloom.build.ext.LibraryCheck;
import ytloom.build.ext.ProjectPrefix;
import ytloom.build.ext.ReferenceChecker;
import ytloom.build.ext.Relocator;
import ytloom.build.fingerprint.FingerprintGenerator;
import ytloom.build.mappings.VersionMappings;
import ytloom.build.model.InjectorDecl;
import ytloom.build.model.InjectorKind;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.ModelReader;
import ytloom.build.model.OptionDecl;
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
import ytloom.build.resolve.ResolvedInject;
import ytloom.build.resolve.TargetResolver;
import ytloom.build.resolve.VersionRange;
import ytloom.runtime.data.AccessEntry;
import ytloom.runtime.data.Catalog;
import ytloom.runtime.data.FieldEntry;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.dex.MethodFrame;
import ytloom.runtime.data.InterfaceEntry;
import ytloom.runtime.data.OptionEntry;
import ytloom.runtime.data.PatchEntry;
import ytloom.runtime.data.VersionData;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Build pipeline steps 1-6: read the model, plan patches, and per version resolve targets, generate bridges,
 * relocate, check references, remap, collect access, dex, and write the patch-time data. Also checks and packages
 * the project's resources and resource transforms; transforms are patch code and stay out of the extension.
 */
public final class LoomDataBuilder {
	private final LoomBuildInput input;
	private final ProjectPrefix prefix;
	private final ProjectModel model;
	private final Map<String, MixinDecl> mixinsByName = new LinkedHashMap<>();
	/** Problems that concern no single version. */
	private final Problems general = new Problems();
	private final List<String> warnings = new ArrayList<>();

	/** Project, api and library classes in named space, plus the libraries' keep rules. */
	private record Extension(Map<String, byte[]> namedClasses, Map<String, String> relocation, Set<String> namedJarClasses,
			Set<String> libraryClasses, List<String> libraryRules) {
	}

	private record VersionOutput(VersionData data, byte[] dex) {
	}

	private LoomDataBuilder(LoomBuildInput input) {
		this.input = input;
		this.prefix = input.prefix();
		this.model = ModelReader.read(input.classRoots());
		model.mixins().forEach(m -> mixinsByName.put(m.className(), m));
	}

	/** @return warnings, e.g. resource names without the project prefix */
	public static List<String> build(LoomBuildInput input, Path outDir) {
		return new LoomDataBuilder(input).run(outDir);
	}

	private List<String> run(Path outDir) {
		PatchPlan plan = PatchPlanner.plan(model, input.projectName(), input.projectDescription());
		Map<String, List<String>> versionsOfMixin = versionsOfMixins();
		Map<String, byte[]> projectClasses = ClassFiles.read(input.classRoots());
		Map<String, byte[]> transformClasses = splitOffTransforms(projectClasses);
		Map<String, byte[]> optionClasses = optionClassesForTransforms(projectClasses, transformClasses);
		ProjectResources resources = checkResources();
		Extension extension = extension(projectClasses);
		checkLibraries(extension, transformClasses);
		Map<String, ApkIndex> apks = new LinkedHashMap<>();
		for (String v : input.versions()) apks.put(v, ApkIndex.read(input.apks().get(v)));
		Map<String, List<String>> fingerprints = fingerprints(apks);

		Map<String, String> patchOfMixin = new HashMap<>();
		for (PlannedPatch p : plan.patches()) p.mixins().forEach(m -> patchOfMixin.put(m, p.id()));
		checkIfOptions(plan);
		Map<String, Problems> problemsByVersion = new LinkedHashMap<>();
		List<VersionOutput> outputs = new ArrayList<>();
		for (String v : input.versions()) {
			Problems problems = new Problems();
			problemsByVersion.put(v, problems);
			VersionOutput out = buildVersion(v, apks.get(v), fingerprints.getOrDefault(v, List.of()), extension, patchOfMixin,
					problems);
			if (out != null) outputs.add(out);
		}
		throwIfProblems(problemsByVersion);

		LoomDataWriter writer = new LoomDataWriter(outDir, prefix.id());
		writer.writeCatalog(new Catalog(prefix.id(), input.projectName(), input.versions(),
				patchEntries(plan, versionsOfMixin, optionClasses.keySet()), !resources.isEmpty()));
		outputs.forEach(out -> writer.writeVersion(out.data(), out.dex()));
		writer.writeResources(resources, input.resDir());
		Map<String, String> transformRelocation = new LinkedHashMap<>();
		model.transforms().forEach(t -> transformRelocation.put(t.className(), prefix.transform(t.className())));
		optionClasses.keySet().forEach(c -> transformRelocation.put(c, prefix.transform(c)));
		transformClasses.putAll(optionClasses);
		writer.writeTransforms(Relocator.relocate(transformClasses, transformRelocation));
		return warnings;
	}

	/** An {@code @IfOption} names a boolean option of the patch that owns its mixin. */
	private void checkIfOptions(PatchPlan plan) {
		for (PlannedPatch p : plan.patches()) {
			for (String mixin : p.mixins()) {
				for (InjectorDecl inject : mixinsByName.get(mixin).injects()) {
					if (inject.ifOption() == null) continue;
					boolean found = p.options().stream().anyMatch(o -> o.key().equals(inject.ifOption()) && o.desc().equals("Z"));
					if (!found) {
						general.add(mixin.replace('/', '.') + "." + inject.handlerName() + ": @IfOption(\"" + inject.ifOption()
								+ "\") names no boolean option of patch " + p.name());
					}
				}
			}
		}
	}

	/** The configured versions (in configured order) any inject of each mixin applies to. */
	private Map<String, List<String>> versionsOfMixins() {
		Map<String, List<String>> versionsOfMixin = new HashMap<>();
		for (MixinDecl mixin : model.mixins()) {
			Set<String> applies = new LinkedHashSet<>();
			for (InjectorDecl inject : mixin.injects()) {
				applies.addAll(TargetResolver.effectiveVersions(mixin, inject, input.versions(), general));
			}
			versionsOfMixin.put(mixin.className(), input.versions().stream().filter(applies::contains).toList());
		}
		return versionsOfMixin;
	}

	/** Checks the resource transforms and removes them and their nested classes from {@code projectClasses}. */
	private Map<String, byte[]> splitOffTransforms(Map<String, byte[]> projectClasses) {
		Map<String, byte[]> transformClasses = new TreeMap<>();
		Set<String> optionOwners = new TreeSet<>();
		model.options().forEach(o -> optionOwners.add(o.className()));
		for (TransformDecl t : model.transforms()) {
			TransformChecker.check(t.className(), projectClasses, optionOwners, general);
			projectClasses.forEach((name, bytes) -> {
				if (name.equals(t.className()) || name.startsWith(t.className() + "$")) transformClasses.put(name, bytes);
			});
		}
		projectClasses.keySet().removeAll(transformClasses.keySet());
		for (String owner : optionOwners) {
			if (transformClasses.containsKey(owner)) {
				general.add("Options of " + owner.replace('/', '.') + " are declared in a resource transform, which mixins"
						+ " cannot read; declare them on the @Patch class or another class");
			}
		}
		return transformClasses;
	}

	/**
	 * Transforms run in the patcher, without the extension, so they read options from copies of the option classes
	 * that hold only the option fields; the runtime sets them before running the transforms. None without transforms.
	 */
	private Map<String, byte[]> optionClassesForTransforms(Map<String, byte[]> projectClasses, Map<String, byte[]> transformClasses) {
		Map<String, byte[]> copies = new TreeMap<>();
		if (model.transforms().isEmpty()) return copies;
		Map<String, List<OptionDecl>> byClass = new TreeMap<>();
		model.options().forEach(o -> byClass.computeIfAbsent(o.className(), k -> new ArrayList<>()).add(o));
		byClass.forEach((cls, options) -> {
			if (transformClasses.containsKey(cls) || !projectClasses.containsKey(cls)) return;
			ClassWriter cw = new ClassWriter(0);
			cw.visit(Opcodes.V11, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, cls, null, "java/lang/Object", null);
			for (OptionDecl o : options) {
				int access = (o.access() & ~Opcodes.ACC_FINAL & ~Opcodes.ACC_PRIVATE & ~Opcodes.ACC_PROTECTED) | Opcodes.ACC_PUBLIC;
				cw.visitField(access, o.field(), o.desc(), null, null).visitEnd();
			}
			cw.visitEnd();
			copies.put(cls, cw.toByteArray());
		});
		return copies;
	}

	/** Scans {@code src/main/res}; the resources must be new in every version, uniquely named and compile with aapt2. */
	private ProjectResources checkResources() {
		ProjectResources resources = input.resDir() == null ? new ProjectResources(List.of(), List.of())
				: ResourceScanner.scan(input.resDir());
		if (resources.isEmpty()) return resources;
		Map<String, ApkResources> apkResources = new LinkedHashMap<>();
		for (String v : input.versions()) {
			Path cacheFile = input.resourceCacheDir().resolve(input.apkMd5s().get(v).toLowerCase(Locale.ROOT) + ".txt");
			apkResources.put(v, ApkResources.read(input.aapt2(), input.apks().get(v), cacheFile));
		}
		ResourceCheck.check(resources, apkResources, input.resourcePrefix(), general, warnings);
		general.addAll(Aapt2.check(input.aapt2(), input.resDir(), resources));
		return resources;
	}

	/**
	 * The classes every version ships: the project's (with mixin handlers opened for the bridges), yt-loom's api without
	 * annotations and the resource API, and the runtime dependencies, all relocated under the project package.
	 */
	private Extension extension(Map<String, byte[]> projectClasses) {
		Map<String, byte[]> named = new TreeMap<>(projectClasses);
		named.replaceAll((name, bytes) -> mixinsByName.containsKey(name) ? HandlerAccess.open(bytes) : bytes);
		Map<String, byte[]> api = ClassFiles.read(List.of(input.apiJar()), name -> !name.startsWith(ApiNames.RES_PACKAGE));
		api.values().removeIf(LoomDataBuilder::isAnnotation);
		named.putAll(api);
		Map<String, byte[]> libs = ClassFiles.read(input.runtimeJars());
		named.putAll(libs);
		Set<String> namedJarClasses = ClassFiles.read(List.of(input.namedJar())).keySet();
		Map<String, String> relocation = relocation(libs.keySet());
		return new Extension(named, relocation, namedJarClasses, libs.keySet(), LibraryRules.read(input.runtimeJars(), relocation, prefix.libRoot()));
	}

	private void checkLibraries(Extension extension, Map<String, byte[]> transformClasses) {
		warnings.addAll(LibraryCheck.checkFiles(input.runtimeJars()));
		Predicate<String> platform = LibraryCheck.platform(input.androidJar());
		Predicate<String> exists = name -> extension.namedClasses().containsKey(name) || platform.test(name)
				|| extension.namedJarClasses().contains(name);
		Map<String, byte[]> project = ClassFiles.read(input.classRoots());
		project.keySet().removeAll(transformClasses.keySet());
		warnings.addAll(LibraryCheck.checkMissing("The project", project, exists));
		for (Path jar : input.runtimeJars()) {
			warnings.addAll(LibraryCheck.checkMissing(jar.getFileName().toString(), ClassFiles.read(List.of(jar)), exists));
		}
		warnings.addAll(LibraryCheck.checkTransforms(transformClasses, extension.libraryClasses()));
	}

	/** {@code ytloom/api/} and every runtime-dependency package move under the project package. */
	private Map<String, String> relocation(Set<String> libClasses) {
		Map<String, String> map = new LinkedHashMap<>();
		map.put(ApiNames.PACKAGE, prefix.api());
		for (String cls : libClasses) {
			int slash = cls.lastIndexOf('/');
			if (slash < 0) continue;
			String pkg = cls.substring(0, slash + 1);
			map.putIfAbsent(pkg, prefix.lib(pkg));
		}
		return map;
	}

	private Map<String, List<String>> fingerprints(Map<String, ApkIndex> apks) {
		try {
			return FingerprintGenerator.generate(apks);
		} catch (LoomBuildException e) {
			general.addAll(e.problems());
			return Map.of();
		}
	}

	/** @return null when the version has problems */
	private VersionOutput buildVersion(String v, ApkIndex apk, List<String> fingerprint, Extension extension,
			Map<String, String> patchOfMixin, Problems problems) {
		VersionMappings mappings = VersionMappings.load(v, input.namedV2(), input.snapshots().get(v));
		Map<String, byte[]> named = new TreeMap<>(extension.namedClasses());
		List<BridgeMethod> bridges = new ArrayList<>();
		for (MixinDecl mixin : model.mixins()) {
			List<ResolvedInject> injects = TargetResolver.resolve(mixin, v, mappings, apk, problems);
			if (injects.isEmpty()) continue;
			BridgeGenerator.Bridge bridge = BridgeGenerator.generate(mixin.className(), injects, prefix);
			named.put(bridge.name(), bridge.classFile());
			bridge.operations().forEach(op -> named.put(op.name(), op.bytes()));
			bridges.addAll(bridge.methods());
		}
		Map<String, byte[]> relocated = Relocator.relocate(named, extension.relocation());
		problems.addAll(ReferenceChecker.check(relocated, extension.namedJarClasses(), mappings, apk));
		if (!problems.isEmpty()) return null;

		Map<String, byte[]> remapped = ExtensionRemapper.remap(relocated, mappings, input.namedJar(), input.androidJar());
		AccessorRewriter.Result rewritten = AccessorRewriter.rewrite(remapped, apk, prefix.id());
		Map<String, byte[]> official = rewritten.classes();
		TreeSet<AccessEntry> access = new TreeSet<>(AccessCollector.collect(official, apk));
		access.addAll(rewritten.calls());
		bridges.forEach(b -> overriddenByAdd(b.inject(), apk).ifPresent(access::add));
		byte[] dex = Dexer.shrink(official, input.androidJar(), prefix.libRoot(), extension.libraryRules());

		List<InterfaceEntry> interfaces = new ArrayList<>();
		for (MixinDecl mixin : model.mixins()) {
			if (mixin.interfaces().isEmpty() || !VersionRange.matches(mixin.versions(), v)) continue;
			for (String target : TargetResolver.targets(mixin, v, mappings, problems)) {
				for (String iface : mixin.interfaces()) {
					String officialIface = mappings.toOfficialClass(iface);
					apk.cls(officialIface).filter(c -> (c.access() & Opcodes.ACC_PUBLIC) == 0)
							.ifPresent(c -> access.add(new AccessEntry(AccessEntry.Kind.CLASS, "L" + officialIface + ";", null, null, false)));
					interfaces.add(new InterfaceEntry(patchOfMixin.get(mixin.className()), "L" + mappings.toOfficialClass(target) + ";",
							"L" + officialIface + ";"));
				}
			}
		}
		Set<FieldEntry> fields = new LinkedHashSet<>();
		List<InjectEntry> injects = new ArrayList<>();
		List<InjectOrderCheck.Labeled> labeled = new ArrayList<>();
		for (BridgeMethod bridge : bridges) {
			ResolvedInject r = bridge.inject();
			String patchId = patchOfMixin.get(r.mixin());
			if (!r.staticHandler()) {
				fields.add(new FieldEntry(patchId, "L" + r.officialOwner() + ";", FieldNames.mixinField(prefix, r.mixin(), r.isStatic()),
						"L" + r.mixin() + ";", r.isStatic()));
			}
			injects.add(injectEntry(patchId, bridge, mappings));
			labeled.add(new InjectOrderCheck.Labeled(injects.get(injects.size() - 1), r.mixin().replace('/', '.') + "." + r.handlerName()));
		}
		InjectOrderCheck.check(labeled, apk, v, problems);
		return new VersionOutput(new VersionData(v, fingerprint, new ArrayList<>(access), new ArrayList<>(fields), injects, interfaces), dex);
	}

	/** An {@code @Add} that overrides a final or non-public YouTube method needs that method widened, as subclass overrides do. */
	private static Optional<AccessEntry> overriddenByAdd(ResolvedInject r, ApkIndex apk) {
		if (r.kind() != InjectorKind.ADD) return Optional.empty();
		List<String> ancestors = apk.ancestors(r.officialOwner());
		for (String ancestor : ancestors.subList(1, ancestors.size())) {
			MemberInfo m = apk.cls(ancestor).map(c -> c.methods().get(r.officialName() + r.officialDesc())).orElse(null);
			if (m == null) continue;
			boolean open = (m.access() & Opcodes.ACC_PUBLIC) != 0 && (m.access() & Opcodes.ACC_FINAL) == 0;
			return open ? Optional.empty() : Optional.of(new AccessEntry(AccessEntry.Kind.METHOD, "L" + ancestor + ";", m.name(), m.desc(), true));
		}
		return Optional.empty();
	}

	/** The inject in dex form; the bridge's descriptor in official names with the relocated callback types. */
	private InjectEntry injectEntry(String patchId, BridgeMethod bridge, VersionMappings mappings) {
		ResolvedInject r = bridge.inject();
		String bridgeDesc = mappings.officialDesc(bridge.namedDesc().replace("L" + ApiNames.PACKAGE, "L" + prefix.api()));
		boolean voidTarget = Type.getMethodType(r.namedDesc()).getReturnType().getSort() == Type.VOID;
		String callbackType = "L" + ApiNames.callback(voidTarget).replace(ApiNames.PACKAGE, prefix.api()) + ";";
		String ifOption = mixinsByName.get(r.mixin()).injects().stream().filter(i -> i.handlerName().equals(r.handlerName()))
				.map(InjectorDecl::ifOption).filter(Objects::nonNull).findFirst().orElse(null);
		return new InjectEntry(patchId, "L" + r.officialOwner() + ";", r.officialName(), r.officialDesc(), r.isStatic(),
				r.cancellable(), "L" + bridge.owner() + ";", bridge.name(), bridgeDesc, callbackType, r.kind().name(), r.at(), r.argIndex(), ifOption,
				r.expectedMatches(), r.shares().stream().map(name -> MethodFrame.SHARE_PREFIX + prefix.id() + "$" + name).toList());
	}

	/** Fails with the general problems first, then each version's under an "In V:" heading. */
	private void throwIfProblems(Map<String, Problems> problemsByVersion) {
		List<String> report = new ArrayList<>(general.list());
		problemsByVersion.forEach((v, problems) -> {
			if (problems.isEmpty()) return;
			report.add("In " + v + ":");
			problems.list().forEach(p -> report.add("  " + p));
		});
		if (!report.isEmpty()) throw new LoomBuildException(report);
	}

	/**
	 * A patch lists the versions its injects apply to; a patch without injects (only transforms or nothing) lists every
	 * configured version.
	 */
	private List<PatchEntry> patchEntries(PatchPlan plan, Map<String, List<String>> versionsOfMixin, Set<String> optionCopies) {
		List<PatchEntry> patches = new ArrayList<>();
		for (PlannedPatch p : plan.patches()) {
			Set<String> versions = new LinkedHashSet<>();
			boolean hasInjects = false;
			for (String mixin : p.mixins()) {
				if (!mixinsByName.get(mixin).injects().isEmpty()) hasInjects = true;
				versions.addAll(versionsOfMixin.get(mixin));
			}
			List<String> listed = hasInjects ? input.versions().stream().filter(versions::contains).toList() : input.versions();
			List<String> transforms = p.transforms().stream().map(prefix::transform).toList();
			List<OptionEntry> options = p.options().stream().map(o -> new OptionEntry(o.key(), o.desc(), o.className(), o.field(),
					o.defaultValue(), o.title(), o.description(), o.required(),
					optionCopies.contains(o.className()) ? prefix.transform(o.className()) : null)).toList();
			patches.add(new PatchEntry(p.id(), p.name(), p.description(), p.dependsOn(), listed, transforms, options));
		}
		return patches;
	}

	private static boolean isAnnotation(byte[] cls) {
		return (new ClassReader(cls).getAccess() & Opcodes.ACC_ANNOTATION) != 0;
	}
}
