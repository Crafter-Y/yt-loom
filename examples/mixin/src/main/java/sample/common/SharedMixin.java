package sample.common;

import android.util.Log;
import youtube.AdSignalsPlaybackStateReporter;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/**
 * Logs every video id the ad-signals reporter is told about. Both patches include this mixin, so it becomes a hidden
 * shared patch applied once.
 */
@Mixin(AdSignalsPlaybackStateReporter.class)
public class SharedMixin {
	public SharedMixin(AdSignalsPlaybackStateReporter target) {
	}

	@Inject(method = "setVideoId", at = @At("HEAD"))
	private void onSetVideoId(String videoId, CallbackInfo ci) {
		Log.i("yt-loom", "shared " + videoId);
	}
}
