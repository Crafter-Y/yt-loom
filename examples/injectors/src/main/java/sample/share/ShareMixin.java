package sample.share;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfoReturnable;
import ytloom.api.Inject;
import ytloom.api.LocalRef;
import ytloom.api.Mixin;
import ytloom.api.Share;

/** @Share hands a value from one handler to another within the same call: here the start time. */
@Mixin(WatchNextRequest.class)
public class ShareMixin {
	@Inject(method = "getRequestKey", at = @At("HEAD"))
	private void start(CallbackInfoReturnable<String> ci, @Share("start") LocalRef<Long> start) {
		start.set(System.nanoTime());
	}

	@Inject(method = "getRequestKey", at = @At("RETURN"))
	private void end(CallbackInfoReturnable<String> ci, @Share("start") LocalRef<Long> start) {
		Log.i("yt-loom", "share: getRequestKey took " + (System.nanoTime() - start.get()) / 1000 + " us");
	}
}
