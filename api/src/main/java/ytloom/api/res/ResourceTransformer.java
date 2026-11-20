package ytloom.api.res;

/** The code of a {@link ResourceTransform}; needs a public no-arg constructor. */
public interface ResourceTransformer {
	void apply(ResourceContext res);
}
