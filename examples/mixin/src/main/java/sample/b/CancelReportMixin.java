package sample.b;

import android.util.Log;
import youtube.AdSignalsPlaybackStateReporter;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.IfOption;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** Cancels setVideoId, so the call StateHolderMixin hooks is never made; only applied while the option is on. */
@IfOption("cancelReports")
@Mixin(AdSignalsPlaybackStateReporter.class)
public class CancelReportMixin {
	public CancelReportMixin(AdSignalsPlaybackStateReporter target) {
	}

	@Inject(method = "setVideoId", at = @At("HEAD"), cancellable = true)
	private void cancel(String videoId, CallbackInfo ci) {
		if (CancelPatch.logCancelled) Log.i("yt-loom", "cancelled " + videoId);
		ci.cancel();
	}
}
