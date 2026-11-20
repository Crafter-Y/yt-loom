package ytloom.build.ext;

import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The project-unique package every shipped yt-loom class lives under, so two bundles never share a class name.
 *
 * @param id  group and name, lowercased, joined by {@code _}, other characters replaced by {@code _}
 * @param pkg {@code ytloom/p/<id>}
 */
public record ProjectPrefix(String id, String pkg) {
	public static ProjectPrefix of(String group, String name) {
		String joined = Stream.of(group, name).filter(s -> s != null && !s.isEmpty()).collect(Collectors.joining("_"));
		String id = joined.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_");
		return new ProjectPrefix(id, "ytloom/p/" + id);
	}
}
