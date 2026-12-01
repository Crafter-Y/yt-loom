package ytloom.api.res;

/** Code that runs inside the patcher: it may use only the JDK, the XML APIs, this package and option fields; needs a public no-arg constructor. */
public interface ResourceTransformer {
	/** Changes the decoded APK; XML files are saved only if this returns normally. */
	void apply(ResourceContext res);
}
