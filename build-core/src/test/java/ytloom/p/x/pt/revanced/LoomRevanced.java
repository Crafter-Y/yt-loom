package ytloom.p.x.pt.revanced;

import app.revanced.patcher.patch.Patch;

/** Test stub of the relocated ReVanced factory for prefix "x". */
public final class LoomRevanced {
	private LoomRevanced() {
	}

	public static Patch patch(String prefixId, String patchId) {
		return new Patch(prefixId, patchId);
	}
}
