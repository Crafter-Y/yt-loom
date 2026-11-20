package ytloom.runtime.data;

/**
 * Names of the public static accessors the core patch adds to YouTube classes, so the extension can call their
 * non-public methods without widening them. Shared by the build (which rewrites calls) and the patch time (which adds
 * the accessors).
 */
public final class AccessorNames {
	public static final String PREFIX = "$loom$";

	private AccessorNames() {
	}

	/** {@code $loom$<prefixId>$call$<name>$<hash of the descriptor>}, stable across builds. */
	public static String of(String prefixId, String name, String descWithReturn) {
		return PREFIX + prefixId + "$call$" + name + "$" + String.format("%08x", descWithReturn.hashCode());
	}
}
