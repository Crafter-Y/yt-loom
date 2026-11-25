package sample.a;

import sample.common.SharedMixin;
import ytloom.api.Option;
import ytloom.api.Patch;

@Patch(name = "LogPatch", description = "Logs the video ids YouTube reports to its ad signals", include = SharedMixin.class)
final class LogPatch {
	@Option(title = "Watch prefix", description = "Logged before the id of each opened video")
	static String watchPrefix = "watch";
}
