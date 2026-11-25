package sample.b;

import ytloom.api.res.ResourceContext;
import ytloom.api.res.ResourceTransform;
import ytloom.api.res.ResourceTransformer;

/**
 * Renames the "General" category of YouTube's settings (string pref_general_category) to the patch's option. The
 * apostrophe of the default checks that the value is escaped for aapt2.
 */
@ResourceTransform
public class RenameTransform implements ResourceTransformer {
	@Override
	public void apply(ResourceContext res) {
		res.strings("values").set("pref_general_category", CancelPatch.generalTitle);
	}
}
