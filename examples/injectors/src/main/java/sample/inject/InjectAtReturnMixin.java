package sample.inject;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.CallbackInfoReturnable;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** @Inject at RETURN sees the value being returned; TAIL runs before the last return. */
@Mixin(WatchNextRequest.class)
public class InjectAtReturnMixin {
	@Inject(method = "getRequestKey", at = @At("RETURN"))
	private void key(CallbackInfoReturnable<String> ci) {
		Log.i("yt-loom", "inject return: request key of " + ci.getReturnValue().length() + " chars");
	}

	@Inject(method = "setVideoId", at = @At("TAIL"))
	private void videoIdSet(String videoId, CallbackInfo ci) {
		Log.i("yt-loom", "inject tail: setVideoId(" + videoId + ") done");
	}
}
