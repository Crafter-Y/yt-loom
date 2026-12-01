package ytloom.build.plan;

import ytloom.build.model.OptionDecl;

import java.util.List;

public record PlannedPatch(String id, String name, String description, List<String> mixins, List<String> transforms,
		List<String> dependsOn, List<OptionDecl> options) {
	public PlannedPatch(String id, String name, String description, List<String> mixins, List<String> transforms,
			List<String> dependsOn) {
		this(id, name, description, mixins, transforms, dependsOn, List.of());
	}
}
