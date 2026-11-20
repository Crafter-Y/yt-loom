package sample.a;

import android.util.Log;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** Logs the id of every video whose watch page YouTube requests; runs on every video open. */
@Mixin(targets = "WatchNextRequest")
public class WatchMixin {
	public WatchMixin(Object target) {
	}

	@Inject(method = "setVideoId", at = @At("HEAD"))
	private void onSetVideoId(String videoId, CallbackInfo ci) {
		Log.i("yt-loom", "watch " + videoId);
	}
}
