package sample.b;

import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** Cancels setVideoId, so the state holder below is never called. */
@Mixin(targets = "AdSignalsPlaybackStateReporter")
public class CancelReportMixin {
	public CancelReportMixin(Object target) {
	}

	@Inject(method = "setVideoId", at = @At("HEAD"), cancellable = true)
	private void cancel(String videoId, CallbackInfo ci) {
		ci.cancel();
	}
}
