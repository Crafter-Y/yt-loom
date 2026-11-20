package ytloom.build.plan;

import ytloom.build.LoomBuildException;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.PatchDecl;
import ytloom.build.model.ProjectModel;
import ytloom.build.model.TransformDecl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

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

		List<String> problems = new ArrayList<>();
		Map<String, PatchDecl> patchesByClass = new LinkedHashMap<>();
		model.patches().forEach(p -> patchesByClass.put(p.className(), p));

		Map<String, String> classByName = new HashMap<>();
		for (PatchDecl p : model.patches()) {
			String previous = classByName.putIfAbsent(p.name(), p.className());
			if (previous != null) {
				problems.add("Duplicate patch name \"" + p.name() + "\": " + binary(previous) + " and " + binary(p.className()));
			}
			for (String dep : p.dependsOn()) {
				if (!patchesByClass.containsKey(dep)) {
					problems.add(binary(p.className()) + " depends on " + binary(dep) + ", which is not a @Patch class");
				}
			}
		}

		Map<String, Set<String>> owners = owners(allMixins, "Mixin", model, problems);
		Map<String, Set<String>> transformOwners = owners(allTransforms, "Resource transform", model, problems);
		if (!problems.isEmpty()) throw new LoomBuildException(problems);

		// Hidden patches: one per distinct owner set of size > 1, numbered by the sorted key.
		Map<String, List<String>> sharedByKey = new TreeMap<>();
		Map<String, Set<String>> ownerSetByKey = new HashMap<>();
		Map<String, List<String>> sharedTransformsByKey = new TreeMap<>();
		Map<String, List<String>> ownMixins = new HashMap<>();
		Map<String, List<String>> ownTransforms = new HashMap<>();
		group(owners, ownMixins, sharedByKey, ownerSetByKey);
		group(transformOwners, ownTransforms, sharedTransformsByKey, ownerSetByKey);
		sharedTransformsByKey.keySet().forEach(key -> sharedByKey.computeIfAbsent(key, k -> new ArrayList<>()));
		Map<String, String> sharedIdByKey = new LinkedHashMap<>();
		int n = 0;
		for (String key : sharedByKey.keySet()) sharedIdByKey.put(key, "shared-" + n++);

		List<PlannedPatch> planned = new ArrayList<>();
		for (PatchDecl p : model.patches()) {
			List<String> deps = new ArrayList<>(p.dependsOn().stream().map(PatchPlanner::binary).toList());
			sharedIdByKey.forEach((key, id) -> {
				if (ownerSetByKey.get(key).contains(p.className())) deps.add(id);
			});
			planned.add(new PlannedPatch(binary(p.className()), p.name(), p.description(),
					List.copyOf(ownMixins.getOrDefault(p.className(), List.of())),
					List.copyOf(ownTransforms.getOrDefault(p.className(), List.of())), List.copyOf(deps)));
		}
		sharedIdByKey.forEach((key, id) -> planned.add(new PlannedPatch(id, null, "", List.copyOf(sharedByKey.get(key)),
				List.copyOf(sharedTransformsByKey.getOrDefault(key, List.of())), List.of())));
		return new PatchPlan(List.copyOf(planned));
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

	/** Splits classes into those of a single owner and those shared by an owner set (keyed by the joined set). */
	private static void group(Map<String, Set<String>> owners, Map<String, List<String>> own,
			Map<String, List<String>> sharedByKey, Map<String, Set<String>> ownerSetByKey) {
		owners.forEach((cls, owning) -> {
			if (owning.size() == 1) {
				own.computeIfAbsent(owning.iterator().next(), k -> new ArrayList<>()).add(cls);
			} else {
				String key = String.join(",", owning);
				sharedByKey.computeIfAbsent(key, k -> new ArrayList<>()).add(cls);
				ownerSetByKey.put(key, owning);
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
