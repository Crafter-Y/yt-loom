package ytloom.build.res;

import ytloom.build.res.ProjectResources.Resource;
import ytloom.build.Problems;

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

	public static void check(ProjectResources resources, Map<String, ApkResources> byVersion, String resourcePrefix,
			Problems problems, List<String> warnings) {
		List<Resource> all = resources.all();

		for (Map.Entry<String, ApkResources> version : new TreeMap<>(byVersion).entrySet()) {
			for (Resource d : all) {
				if (version.getValue().contains(d.type(), d.name())) {
					problems.add("In " + version.getKey() + ": resource " + d.key() + " (" + d.path()
							+ ") already exists in YouTube");
				}
			}
		}

		Map<String, Resource> seen = new HashMap<>();
		for (Resource d : all) {
			Resource earlier = seen.putIfAbsent(ProjectResources.qualifiers(d.path()) + "|" + d.key(), d);
			if (earlier != null) {
				problems.add("Resource " + d.key() + " is defined twice: " + earlier.path() + " and " + d.path());
			}
		}

		Set<String> unprefixed = new LinkedHashSet<>();
		for (Resource d : all) {
			if (!d.name().startsWith(resourcePrefix)) unprefixed.add(d.key());
		}
		for (String key : unprefixed) warnings.add(key + " does not start with " + resourcePrefix);
	}
}
