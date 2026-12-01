package ytloom.build.bundle;

public enum BackendSpec {
	REVANCED("rvp", "app/revanced/patcher/patch/Patch", "ytloom/runtime/revanced/LoomRevanced"),
	MORPHE("mpp", "app/morphe/patcher/patch/Patch", "ytloom/runtime/morphe/LoomMorphe");

	private final String extension;
	private final String patchType;
	private final String factory;

	BackendSpec(String extension, String patchType, String factory) {
		this.extension = extension;
		this.patchType = patchType;
		this.factory = factory;
	}

	public String extension() {
		return extension;
	}

	public String patchType() {
		return patchType;
	}

	public String factory() {
		return factory;
	}
}
