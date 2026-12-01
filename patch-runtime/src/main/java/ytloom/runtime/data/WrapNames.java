package ytloom.runtime.data;

public final class WrapNames {
	private WrapNames() {
	}

	public static String original(String prefixId, String bridgeOwner, String bridgeName) {
		return AccessorNames.PREFIX + prefixId + "$" + bridgeOwner.replace('/', '_').replace('$', '_') + "$" + bridgeName.replace('$', '_');
	}

	public static String superCall(String prefixId, String bridgeOwner, String bridgeName) {
		return original(prefixId, bridgeOwner, bridgeName) + "$super";
	}
}
