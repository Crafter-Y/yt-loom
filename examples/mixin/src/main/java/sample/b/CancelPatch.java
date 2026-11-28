package sample.b;

import sample.common.SharedMixin;
import ytloom.api.Option;
import ytloom.api.Patch;

@Patch(name = "CancelPatch", description = "Stops reporting video ids to the ad signals", include = SharedMixin.class)
final class CancelPatch {
	@Option(title = "Log cancelled", description = "Logs each video id whose report is cancelled")
	static boolean logCancelled = true;

	@Option(title = "Cancel reports", description = "Cancels the reports; off leaves setVideoId alone")
	static boolean cancelReports = true;
}
