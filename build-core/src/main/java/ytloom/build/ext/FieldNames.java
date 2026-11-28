package ytloom.build.ext;

/** Names of the members yt-loom adds to YouTube classes. */
public final class FieldNames {
	public static final String PREFIX = "$loom$";

	private FieldNames() {
	}

	/** The field holding a mixin's instance on its target: {@code $loom$<id>$<mixin, / and $ as _>}, plus {@code $s} when static. */
	public static String mixinField(ProjectPrefix prefix, String mixinInternalName, boolean isStatic) {
		return PREFIX + prefix.id() + "$" + mixinInternalName.replace('/', '_').replace('$', '_') + (isStatic ? "$s" : "");
	}
}
