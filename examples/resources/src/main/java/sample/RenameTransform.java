package sample;

import ytloom.api.res.ResourceContext;
import ytloom.api.res.ResourceTransform;
import ytloom.api.res.ResourceTransformer;

/** Renames YouTube's "General" settings category to the option's value while patching. */
@ResourceTransform
public class RenameTransform implements ResourceTransformer {
	@Override
	public void apply(ResourceContext res) {
		res.strings("values").set("pref_general_category", ResourcesPatch.generalTitle);
	}
}
