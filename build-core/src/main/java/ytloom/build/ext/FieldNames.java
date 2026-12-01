package ytloom.build.ext;

public final class FieldNames {
	public static final String PREFIX = "$loom$";

	private FieldNames() {
	}

	public static String mixinField(ProjectPrefix prefix, String mixinInternalName, boolean isStatic) {
		return PREFIX + prefix.id() + "$" + mixinInternalName.replace('/', '_').replace('$', '_') + (isStatic ? "$s" : "");
	}
}
