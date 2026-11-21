package ytloom.build.plan;

import ytloom.build.LoomBuildException;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.PatchDecl;
import ytloom.build.model.ProjectModel;
import ytloom.build.model.TransformDecl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Decides which patches a project produces. Without {@code @Patch}, the project is one patch. With it, each
 * {@code @Patch} owns the mixins and resource transforms of its package (and subpackages) plus its {@code include};
 * a class with several owners goes into a hidden patch that all of them depend on, one hidden patch per distinct
 * owner set.
 */
public final class PatchPlanner {
	private PatchPlanner() {
	}

	public static PatchPlan plan(ProjectModel model, String projectName, String projectDescription) {
		List<String> allMixins = model.mixins().stream().map(MixinDecl::className).sorted().toList();
		List<String> allTransforms = model.transforms().stream().map(TransformDecl::className).sorted().toList();
		if (model.patches().isEmpty()) {
			return new PatchPlan(List.of(new PlannedPatch(projectName, projectName,
					projectDescription == null ? "" : projectDescription, allMixins, allTransforms, List.of())));
		}

		List<String> problems = validate(model);
		Map<String, Set<String>> mixinOwners = owners(allMixins, "Mixin", model, problems);
		Map<String, Set<String>> transformOwners = owners(allTransforms, "Resource transform", model, problems);
		if (!problems.isEmpty()) throw new LoomBuildException(problems);

		Map<String, List<String>> ownMixins = new HashMap<>();
		Map<String, List<String>> ownTransforms = new HashMap<>();
		Map<String, Shared> shared = new TreeMap<>();
		group(mixinOwners, ownMixins, shared, Shared::mixins);
		group(transformOwners, ownTransforms, shared, Shared::transforms);
		List<Shared> hidden = new ArrayList<>(shared.values());

		List<PlannedPatch> planned = new ArrayList<>();
		for (PatchDecl p : model.patches()) {
			List<String> deps = new ArrayList<>(p.dependsOn().stream().map(PatchPlanner::binary).toList());
			for (int i = 0; i < hidden.size(); i++) {
				if (hidden.get(i).owners().contains(p.className())) deps.add(sharedId(i));
			}
			planned.add(new PlannedPatch(binary(p.className()), p.name(), p.description(),
					List.copyOf(ownMixins.getOrDefault(p.className(), List.of())),
					List.copyOf(ownTransforms.getOrDefault(p.className(), List.of())), List.copyOf(deps)));
		}
		for (int i = 0; i < hidden.size(); i++) {
			planned.add(new PlannedPatch(sharedId(i), null, "", List.copyOf(hidden.get(i).mixins()),
					List.copyOf(hidden.get(i).transforms()), List.of()));
		}
		return new PatchPlan(List.copyOf(planned));
	}

	/** The classes an owner set of several patches shares; it becomes one hidden patch they all depend on. */
	private record Shared(Set<String> owners, List<String> mixins, List<String> transforms) {
		Shared(Set<String> owners) {
			this(owners, new ArrayList<>(), new ArrayList<>());
		}
	}

	/** Hidden patches are numbered in the order of their sorted owner-set keys. */
	private static String sharedId(int index) {
		return "shared-" + index;
	}

	/** Duplicate patch names and dependencies on classes that are no {@code @Patch}. */
	private static List<String> validate(ProjectModel model) {
		List<String> problems = new ArrayList<>();
		Set<String> patchClasses = new HashSet<>();
		model.patches().forEach(p -> patchClasses.add(p.className()));
		Map<String, String> classByName = new HashMap<>();
		for (PatchDecl p : model.patches()) {
			String previous = classByName.putIfAbsent(p.name(), p.className());
			if (previous != null) {
				problems.add("Duplicate patch name \"" + p.name() + "\": " + binary(previous) + " and " + binary(p.className()));
			}
			for (String dep : p.dependsOn()) {
				if (!patchClasses.contains(dep)) {
					problems.add(binary(p.className()) + " depends on " + binary(dep) + ", which is not a @Patch class");
				}
			}
		}
		return problems;
	}

	/** Class to owning patch classes (sorted); a class without owner is a problem. */
	private static Map<String, Set<String>> owners(List<String> classes, String kind, ProjectModel model, List<String> problems) {
		Map<String, Set<String>> owners = new TreeMap<>();
		for (String cls : classes) {
			Set<String> owning = new TreeSet<>();
			for (PatchDecl p : model.patches()) {
				if (inPackageOf(cls, p.className()) || p.include().contains(cls)) owning.add(p.className());
			}
			if (owning.isEmpty()) {
				problems.add(kind + " " + binary(cls) + " belongs to no @Patch: move it into a @Patch's package or add it to a @Patch's include");
			}
			owners.put(cls, owning);
		}
		return owners;
	}

	/**
	 * Puts each class of a single owner into {@code own}, and each class of several owners into the {@link Shared} of
	 * that owner set (keyed by the joined set, so hidden patches are numbered in a stable order).
	 */
	private static void group(Map<String, Set<String>> owners, Map<String, List<String>> own, Map<String, Shared> shared,
			Function<Shared, List<String>> list) {
		owners.forEach((cls, owning) -> {
			if (owning.size() == 1) {
				own.computeIfAbsent(owning.iterator().next(), k -> new ArrayList<>()).add(cls);
			} else {
				list.apply(shared.computeIfAbsent(String.join(",", owning), k -> new Shared(owning))).add(cls);
			}
		});
	}

	/** Whether {@code cls} lies in the package of {@code patchClass} or one of its subpackages. */
	static boolean inPackageOf(String cls, String patchClass) {
		int slash = patchClass.lastIndexOf('/');
		if (slash < 0) return true; // the default package's subpackages are all packages
		return cls.startsWith(patchClass.substring(0, slash + 1));
	}

	static String binary(String internalName) {
		return internalName.replace('/', '.');
	}
}
