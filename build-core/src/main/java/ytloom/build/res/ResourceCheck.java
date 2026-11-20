package ytloom.build.res;

import ytloom.build.res.ProjectResources.FileRes;
import ytloom.build.res.ProjectResources.ValueRes;
import ytloom.build.resolve.Problems;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Checks that project resources only add: no name YouTube already has, no name defined twice, the project prefix. */
public final class ResourceCheck {
	private ResourceCheck() {
	}

	/** One resource declaration, from a file or a values element. */
	private record Declared(String type, String name, String path) {
		String key() {
			return type + "/" + name;
		}
	}

	public static void check(ProjectResources resources, Map<String, ApkResources> byVersion, String resourcePrefix,
			Problems problems, List<String> warnings) {
		List<Declared> all = new ArrayList<>();
		for (FileRes f : resources.files()) all.add(new Declared(f.type(), f.name(), f.path()));
		for (ValueRes v : resources.values()) all.add(new Declared(v.type(), v.name(), v.path()));

		for (Map.Entry<String, ApkResources> version : new TreeMap<>(byVersion).entrySet()) {
			for (Declared d : all) {
				if (version.getValue().contains(d.type(), d.name())) {
					problems.add("In " + version.getKey() + ": resource " + d.key() + " (" + d.path()
							+ ") already exists in YouTube");
				}
			}
		}

		Map<String, Declared> seen = new HashMap<>();
		for (Declared d : all) {
			Declared earlier = seen.putIfAbsent(ProjectResources.qualifiers(d.path()) + "|" + d.key(), d);
			if (earlier != null) {
				problems.add("Resource " + d.key() + " is defined twice: " + earlier.path() + " and " + d.path());
			}
		}

		Set<String> unprefixed = new LinkedHashSet<>();
		for (Declared d : all) {
			if (!d.name().startsWith(resourcePrefix)) unprefixed.add(d.key());
		}
		for (String key : unprefixed) warnings.add(key + " does not start with " + resourcePrefix);
	}
}
