package sample.b;

import youtube.AdSignalsPlaybackStateReporter;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** Cancels setVideoId, so the call StateHolderMixin hooks is never made. */
@Mixin(AdSignalsPlaybackStateReporter.class)
public class CancelReportMixin {
	public CancelReportMixin(AdSignalsPlaybackStateReporter target) {
	}

	@Inject(method = "setVideoId", at = @At("HEAD"), cancellable = true)
	private void cancel(String videoId, CallbackInfo ci) {
		ci.cancel();
	}
}
