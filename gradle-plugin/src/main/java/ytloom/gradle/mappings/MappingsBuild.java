package ytloom.gradle.mappings;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One yt-re mappings build, {@code <version>+build.<N>}. {@code N} is a CI build number, or {@code local} for assets
 * built in a checkout without {@code BUILD_NUMBER}.
 */
public record MappingsBuild(String version, String build) {
	private static final Pattern FORMAT = Pattern.compile("(\\d+(?:\\.\\d+)*)\\+build\\.(\\d+|local)");

	public MappingsBuild {
		if (!FORMAT.matcher(version + "+build." + build).matches()) {
			throw new IllegalArgumentException("Not a mappings build <version>+build.<N>: " + version + "+build." + build);
		}
	}

	public static MappingsBuild parse(String text) {
		Matcher m = text == null ? null : FORMAT.matcher(text);
		if (m == null || !m.matches()) {
			throw new IllegalArgumentException("Not a mappings build <version>+build.<N> (e.g. 20.21.37+build.12): " + text);
		}
		return new MappingsBuild(m.group(1), m.group(2));
	}

	public static boolean isValid(String text) {
		return text != null && FORMAT.matcher(text).matches();
	}

	/** The numeric build, or -1 for {@code local}. */
	public int number() {
		return build.equals("local") ? -1 : Integer.parseInt(build);
	}

	@Override
	public String toString() {
		return version + "+build." + build;
	}
}
