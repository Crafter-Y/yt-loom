package ytloom.build.ext;

import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The project-unique package every shipped yt-loom class lives under, so two bundles never share a class name. It
 * also decides where each kind of shipped class goes below that package.
 *
 * @param id  group and name, lowercased, joined by {@code _}, other characters replaced by {@code _}
 * @param pkg {@code ytloom/p/<id>}
 */
public record ProjectPrefix(String id, String pkg) {
	public static ProjectPrefix of(String group, String name) {
		String joined = Stream.of(group, name).filter(s -> s != null && !s.isEmpty()).collect(Collectors.joining("_"));
		return ofId(joined.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_"));
	}

	/** The prefix of an id computed earlier by {@link #of}. */
	public static ProjectPrefix ofId(String id) {
		return new ProjectPrefix(id, "ytloom/p/" + id);
	}

	/** Where yt-loom's api ({@code ytloom/api/}) is relocated to, with trailing {@code /}. */
	public String api() {
		return pkg + "/api/";
	}

	/** Where a runtime dependency's package (with trailing {@code /}) is relocated to. */
	public String lib(String packagePrefix) {
		return libRoot() + packagePrefix;
	}

	/** Parent of every relocated runtime dependency, with trailing {@code /}. */
	public String libRoot() {
		return pkg + "/lib/";
	}

	/** A resource transform's name in the bundle; its nested classes move with it. */
	public String transform(String transformClass) {
		return pkg + "/t/" + transformClass;
	}

	/** Where the patch-time runtime ({@code ytloom/runtime/}) is relocated to, with trailing {@code /}. */
	public String patchRuntime() {
		return pkg + "/pt/";
	}
}
