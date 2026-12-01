package sample;

import ytloom.api.res.ResourceContext;
import ytloom.api.res.ResourceTransform;
import ytloom.api.res.ResourceTransformer;

@ResourceTransform
public class RenameTransform implements ResourceTransformer {
	@Override
	public void apply(ResourceContext res) {
		res.strings("values").set("pref_general_category", ResourcesPatch.generalTitle);
	}
}
