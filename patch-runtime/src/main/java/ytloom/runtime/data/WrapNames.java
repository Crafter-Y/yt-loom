package ytloom.runtime.data;

/** Names of methods yt-loom adds next to a wrapped or added method; shared by the build and the patch time. */
public final class WrapNames {
	private WrapNames() {
	}

	/** Where {@code @WrapMethod} moves the original body: {@code $loom$<prefixId>$<bridge class>$<bridge method>}. */
	public static String original(String prefixId, String bridgeOwner, String bridgeName) {
		return AccessorNames.PREFIX + prefixId + "$" + bridgeOwner.replace('/', '_').replace('$', '_') + "$" + bridgeName.replace('$', '_');
	}

	/** The method {@code @Add} adds beside the added one to call the super implementation. */
	public static String superCall(String prefixId, String bridgeOwner, String bridgeName) {
		return original(prefixId, bridgeOwner, bridgeName) + "$super";
	}
}
