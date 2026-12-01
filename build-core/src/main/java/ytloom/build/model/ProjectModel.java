package ytloom.build.model;

import java.util.List;

public record ProjectModel(List<MixinDecl> mixins, List<PatchDecl> patches, List<TransformDecl> transforms,
		List<OptionDecl> options) {
	public ProjectModel(List<MixinDecl> mixins, List<PatchDecl> patches, List<TransformDecl> transforms) {
		this(mixins, patches, transforms, List.of());
	}
}
