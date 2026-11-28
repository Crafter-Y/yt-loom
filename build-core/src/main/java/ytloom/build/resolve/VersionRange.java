package ytloom.build.resolve;

import java.util.List;

/** An entry of {@code versions}: {@code 20.21.37}, {@code 20.26.46..}, {@code ..20.31.42} or {@code 20.26.46..20.37.48}, both ends included. */
public record VersionRange(int[] lower, int[] upper) {
	public static VersionRange parse(String text) {
		int dots = text.indexOf("..");
		if (dots < 0) {
			int[] exact = parts(text);
			return new VersionRange(exact, exact);
		}
		String from = text.substring(0, dots).trim();
		String to = text.substring(dots + 2).trim();
		if (from.isEmpty() && to.isEmpty()) throw new IllegalArgumentException("a version range needs at least one end: " + text);
		return new VersionRange(from.isEmpty() ? null : parts(from), to.isEmpty() ? null : parts(to));
	}

	public boolean contains(String version) {
		int[] v = parts(version);
		return (lower == null || compare(v, lower) >= 0) && (upper == null || compare(v, upper) <= 0);
	}

	/** Whether any of {@code entries} contains {@code version}; no entries means every version. */
	public static boolean matches(List<String> entries, String version) {
		if (entries.isEmpty()) return true;
		for (String entry : entries) {
			try {
				if (parse(entry).contains(version)) return true;
			} catch (IllegalArgumentException e) {
				// Malformed entries are reported once, by TargetResolver.effectiveVersions.
			}
		}
		return false;
	}

	private static int[] parts(String version) {
		String[] split = version.trim().split("\\.");
		int[] parts = new int[split.length];
		try {
			for (int i = 0; i < split.length; i++) parts[i] = Integer.parseInt(split[i]);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("not a version: " + version, e);
		}
		return parts;
	}

	private static int compare(int[] a, int[] b) {
		for (int i = 0; i < Math.max(a.length, b.length); i++) {
			int x = i < a.length ? a[i] : 0;
			int y = i < b.length ? b[i] : 0;
			if (x != y) return Integer.compare(x, y);
		}
		return 0;
	}
}
