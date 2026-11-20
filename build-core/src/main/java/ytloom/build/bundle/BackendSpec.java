package ytloom.build.bundle;

/** What differs between patcher backends at build time. Names are internal. */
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

	/** Bundle file extension. */
	public String extension() {
		return extension;
	}

	/** The patcher's patch class; generated fields have this type. */
	public String patchType() {
		return patchType;
	}

	/** The backend runtime's factory with {@code patch(String prefixId, String patchId)}, before relocation. */
	public String factory() {
		return factory;
	}
}
