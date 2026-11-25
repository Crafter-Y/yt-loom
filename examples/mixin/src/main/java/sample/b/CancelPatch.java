package sample.b;

import sample.common.SharedMixin;
import ytloom.api.Option;
import ytloom.api.Patch;

@Patch(name = "CancelPatch", description = "Stops reporting video ids to the ad signals", include = SharedMixin.class)
final class CancelPatch {
	@Option(title = "General title", description = "Title of the General category in YouTube's settings")
	static String generalTitle = "Loom's General";
}
