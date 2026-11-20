package ytloom.build.model;

import java.util.List;
import java.util.Set;

/**
 * The project's mixins, patches and resource transforms, read from its compiled classes; {@code classes} holds every
 * class (internal names).
 */
public record ProjectModel(List<MixinDecl> mixins, List<PatchDecl> patches, Set<String> classes,
		List<TransformDecl> transforms) {
}
