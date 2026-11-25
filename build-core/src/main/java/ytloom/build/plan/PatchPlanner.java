package ytloom.build.plan;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import ytloom.build.LoomBuildException;
import ytloom.build.model.MixinDecl;
import ytloom.build.model.OptionDecl;
import ytloom.build.model.PatchDecl;
import ytloom.build.model.ProjectModel;
import ytloom.build.model.TransformDecl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
		List<String> optionProblems = checkOptions(model.options());
		if (model.patches().isEmpty()) {
			checkUniqueKeys(model.options(), projectName, optionProblems);
			if (!optionProblems.isEmpty()) throw new LoomBuildException(optionProblems);
			return new PatchPlan(List.of(new PlannedPatch(projectName, projectName,
					projectDescription == null ? "" : projectDescription, allMixins, allTransforms, List.of(),
					model.options())));
		}

		List<String> problems = validate(model);
		problems.addAll(optionProblems);
		Map<String, Set<String>> mixinOwners = owners(allMixins, "Mixin", model, problems);
		Map<String, Set<String>> transformOwners = owners(allTransforms, "Resource transform", model, problems);
		Map<String, List<OptionDecl>> ownOptions = optionOwners(model, problems);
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
					List.copyOf(ownTransforms.getOrDefault(p.className(), List.of())), List.copyOf(deps),
					List.copyOf(ownOptions.getOrDefault(p.className(), List.of()))));
		}
		for (int i = 0; i < hidden.size(); i++) {
			planned.add(new PlannedPatch(sharedId(i), null, "", List.copyOf(hidden.get(i).mixins()),
					List.copyOf(hidden.get(i).transforms()), List.of()));
		}
		return new PatchPlan(List.copyOf(planned));
	}

	/** Field shape and default of each option. */
	private static List<String> checkOptions(List<OptionDecl> options) {
		List<String> problems = new ArrayList<>();
		for (OptionDecl o : options) {
			String field = "Option " + binary(o.className()) + "." + o.field();
			if ((o.access() & Opcodes.ACC_STATIC) == 0) problems.add(field + " must be static");
			if ((o.access() & Opcodes.ACC_FINAL) != 0) {
				problems.add(field + " must not be final: javac copies a final constant into the code that reads it, so"
						+ " the value set when patching would not reach it");
			}
			if (!OPTION_TYPES.contains(o.desc())) {
				problems.add(field + " has type " + Type.getType(o.desc()).getClassName()
						+ "; options are String, boolean, int or long");
			} else if (!o.constantInit()) {
				problems.add(field + " must be initialized with a constant, which is its default");
			}
		}
		return problems;
	}

	private static final List<String> OPTION_TYPES = List.of("Ljava/lang/String;", "Z", "I", "J");

	/**
	 * Each option belongs to the {@code @Patch} it is declared on, else to the one patch owning its class (package or
	 * include). A class of several owners would make it an option of a hidden patch, which nobody could set.
	 */
	private static Map<String, List<OptionDecl>> optionOwners(ProjectModel model, List<String> problems) {
		Set<String> patchClasses = new HashSet<>();
		model.patches().forEach(p -> patchClasses.add(p.className()));
		Map<String, List<OptionDecl>> own = new TreeMap<>();
		for (OptionDecl o : model.options()) {
			Set<String> owning = new TreeSet<>();
			if (patchClasses.contains(o.className())) {
				owning.add(o.className());
			} else {
				for (PatchDecl p : model.patches()) {
					if (inPackageOf(o.className(), p.className()) || p.include().contains(o.className())) owning.add(p.className());
				}
			}
			String field = "Option " + binary(o.className()) + "." + o.field();
			if (owning.isEmpty()) {
				problems.add(field + " belongs to no @Patch: declare it on a @Patch class, in a @Patch's package or in a"
						+ " class a @Patch includes");
			} else if (owning.size() > 1) {
				problems.add(field + " belongs to several patches (" + String.join(", ", owning.stream().map(PatchPlanner::binary).toList())
						+ "): declare it on one @Patch class or in the package of one of them");
			} else {
				own.computeIfAbsent(owning.iterator().next(), k -> new ArrayList<>()).add(o);
			}
		}
		own.forEach((patch, options) -> checkUniqueKeys(options, binary(patch), problems));
		return own;
	}

	private static void checkUniqueKeys(List<OptionDecl> options, String patch, List<String> problems) {
		Map<String, OptionDecl> byKey = new HashMap<>();
		for (OptionDecl o : options) {
			OptionDecl previous = byKey.putIfAbsent(o.key(), o);
			if (previous != null) {
				problems.add("Patch " + patch + " has two options with key \"" + o.key() + "\": " + binary(previous.className())
						+ "." + previous.field() + " and " + binary(o.className()) + "." + o.field());
			}
		}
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
