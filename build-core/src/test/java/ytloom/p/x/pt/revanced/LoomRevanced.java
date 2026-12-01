package ytloom.p.x.pt.revanced;

import app.revanced.patcher.patch.Patch;

public final class LoomRevanced {
	private LoomRevanced() {
	}

	public static Patch patch(String prefixId, String patchId) {
		return new Patch(prefixId, patchId);
	}
}
