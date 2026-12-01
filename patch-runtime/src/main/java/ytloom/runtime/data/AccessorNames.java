package ytloom.runtime.data;

public final class AccessorNames {
	public static final String PREFIX = "$loom$";

	private AccessorNames() {
	}

	public static String of(String prefixId, String name, String descWithReturn) {
		return PREFIX + prefixId + "$call$" + name + "$" + String.format("%08x", descWithReturn.hashCode());
	}
}
