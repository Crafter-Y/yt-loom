package ytloom.build.model;

import java.util.List;

/** The project's mixins, patches and resource transforms, read from its compiled classes. */
public record ProjectModel(List<MixinDecl> mixins, List<PatchDecl> patches, List<TransformDecl> transforms) {
}
