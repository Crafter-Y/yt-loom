package sample.a;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** Logs the id of every video whose watch page YouTube requests; runs on every video open. */
@Mixin(WatchNextRequest.class)
public class WatchMixin {
	public WatchMixin(WatchNextRequest target) {
	}

	@Inject(method = "setVideoId", at = @At("HEAD"))
	private void onSetVideoId(String videoId, CallbackInfo ci) {
		Log.i("yt-loom", LogPatch.watchPrefix + " " + videoId);
	}

	/** Applies only from 20.37.48 on: {@code versions} takes exact versions and ranges. */
	@Inject(method = "setVideoId", at = @At("HEAD"), versions = "20.37.48..")
	private void onSetVideoIdNewer(String videoId, CallbackInfo ci) {
		Log.i("yt-loom", "watch on 20.37.48 or newer " + videoId);
	}
}
