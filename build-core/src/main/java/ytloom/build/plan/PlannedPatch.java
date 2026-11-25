package ytloom.build.plan;

import ytloom.build.model.OptionDecl;

import java.util.List;

/**
 * @param name       null for a hidden patch
 * @param mixins     internal names of the mixins this patch applies
 * @param transforms internal names of the resource transforms this patch runs
 * @param dependsOn  ids of other planned patches
 * @param options    the options of this patch (never of a hidden one)
 */
public record PlannedPatch(String id, String name, String description, List<String> mixins, List<String> transforms,
		List<String> dependsOn, List<OptionDecl> options) {
	public PlannedPatch(String id, String name, String description, List<String> mixins, List<String> transforms,
			List<String> dependsOn) {
		this(id, name, description, mixins, transforms, dependsOn, List.of());
	}
}
