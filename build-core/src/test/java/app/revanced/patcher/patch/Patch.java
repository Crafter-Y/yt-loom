package app.revanced.patcher.patch;

/** Test stub of ReVanced's Patch: records what the factory was asked for. */
public class Patch {
	public final String prefixId;
	public final String patchId;

	public Patch(String prefixId, String patchId) {
		this.prefixId = prefixId;
		this.patchId = patchId;
	}
}
