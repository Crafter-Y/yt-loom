package ytloom.build.plan;

import ytloom.build.LoomBuildException;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.PatchDecl;
import ytloom.build.model.ProjectModel;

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
 * {@code @Patch} owns the mixins of its package (and subpackages) plus its {@code include}; a mixin with several
 * owners goes into a hidden patch that all of them depend on, one hidden patch per distinct owner set.
 */
public final class PatchPlanner {
	private PatchPlanner() {
	}

	public static PatchPlan plan(ProjectModel model, String projectName, String projectDescription) {
		List<String> allMixins = model.mixins().stream().map(MixinDecl::className).sorted().toList();
		if (model.patches().isEmpty()) {
			return new PatchPlan(List.of(new PlannedPatch(projectName, projectName,
					projectDescription == null ? "" : projectDescription, allMixins, List.of())));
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

		// mixin → owning patch classes (sorted)
		Map<String, Set<String>> owners = new TreeMap<>();
		for (String mixin : allMixins) {
			Set<String> owning = new TreeSet<>();
			for (PatchDecl p : model.patches()) {
				if (inPackageOf(mixin, p.className()) || p.include().contains(mixin)) owning.add(p.className());
			}
			if (owning.isEmpty()) {
				problems.add("Mixin " + binary(mixin) + " belongs to no @Patch: move it into a @Patch's package or add it to a @Patch's include");
			}
			owners.put(mixin, owning);
		}
		if (!problems.isEmpty()) throw new LoomBuildException(problems);

		// Hidden patches: one per distinct owner set of size > 1, numbered by the sorted key.
		Map<String, List<String>> sharedByKey = new TreeMap<>();
		Map<String, Set<String>> ownerSetByKey = new HashMap<>();
		Map<String, List<String>> ownMixins = new HashMap<>();
		owners.forEach((mixin, owning) -> {
			if (owning.size() == 1) {
				ownMixins.computeIfAbsent(owning.iterator().next(), k -> new ArrayList<>()).add(mixin);
			} else {
				String key = String.join(",", owning);
				sharedByKey.computeIfAbsent(key, k -> new ArrayList<>()).add(mixin);
				ownerSetByKey.put(key, owning);
			}
		});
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
					List.copyOf(ownMixins.getOrDefault(p.className(), List.of())), List.copyOf(deps)));
		}
		sharedIdByKey.forEach((key, id) -> planned.add(new PlannedPatch(id, null, "", List.copyOf(sharedByKey.get(key)), List.of())));
		return new PatchPlan(List.copyOf(planned));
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
