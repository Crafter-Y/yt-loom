package sample.a;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.Mixin;

@Mixin(WatchNextRequest.class)
public class WatchMixin {
	public WatchMixin(WatchNextRequest target) {
	}

	@Inject(method = "setVideoId", at = @At("HEAD"))
	private void onSetVideoId(String videoId, CallbackInfo ci) {
		Log.i("yt-loom", LogPatch.watchPrefix + " " + videoId);
	}

	@Inject(method = "setVideoId", at = @At("HEAD"), versions = "20.37.48..")
	private void onSetVideoIdNewer(String videoId, CallbackInfo ci) {
		Log.i("yt-loom", "watch on 20.37.48 or newer " + videoId);
	}
}
