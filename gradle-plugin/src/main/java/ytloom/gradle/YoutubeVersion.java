package ytloom.gradle;

import java.util.Arrays;
import java.util.Collection;

/** A YouTube version such as {@code 20.21.37}, compared numerically part by part. */
public record YoutubeVersion(int[] parts) implements Comparable<YoutubeVersion> {
	public static YoutubeVersion parse(String version) {
		if (version == null || !version.matches("\\d+(\\.\\d+)*")) {
			throw new IllegalArgumentException("Not a YouTube version (dot-separated numbers): " + version);
		}
		return new YoutubeVersion(Arrays.stream(version.split("\\.")).mapToInt(Integer::parseInt).toArray());
	}

	/** The highest of the given versions, returned in its original spelling. */
	public static String newest(Collection<String> versions) {
		String newest = null;
		for (String version : versions) {
			if (newest == null || parse(version).compareTo(parse(newest)) > 0) newest = version;
		}
		if (newest == null) throw new IllegalArgumentException("No versions given");
		return newest;
	}

	@Override
	public int compareTo(YoutubeVersion other) {
		return Arrays.compare(parts, other.parts);
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof YoutubeVersion v && Arrays.equals(parts, v.parts);
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(parts);
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < parts.length; i++) {
			if (i > 0) sb.append('.');
			sb.append(parts[i]);
		}
		return sb.toString();
	}
}
