package ytloom.build.model;

/** A {@code @ResourceTransform} class (internal name). */
public record TransformDecl(String className, boolean implementsTransformer, boolean hasPublicNoArgCtor) {
}
