package ytloom.build.ext;

import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record ProjectPrefix(String id, String pkg) {
	public static ProjectPrefix of(String group, String name) {
		String joined = Stream.of(group, name).filter(s -> s != null && !s.isEmpty()).collect(Collectors.joining("_"));
		return ofId(joined.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_"));
	}

	public static ProjectPrefix ofId(String id) {
		return new ProjectPrefix(id, "ytloom/p/" + id);
	}

	public String api() {
		return pkg + "/api/";
	}

	public String lib(String packagePrefix) {
		return libRoot() + packagePrefix;
	}

	public String libRoot() {
		return pkg + "/lib/";
	}

	public String transform(String transformClass) {
		return pkg + "/t/" + transformClass;
	}

	public String patchRuntime() {
		return pkg + "/pt/";
	}
}
