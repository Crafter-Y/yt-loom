package sample.inject;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfoReturnable;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** @Inject before a field read (opcode GETFIELD); cancellable, so ci.setReturnValue(…) here would return early. */
@Mixin(WatchNextRequest.class)
public class InjectAtFieldMixin {
	@Inject(method = "getRequestKey", at = @At(value = "FIELD", target = "Lyoutube/WatchNextRequest;videoId:Ljava/lang/String;", opcode = At.GETFIELD),
			cancellable = true)
	private void beforeVideoId(CallbackInfoReturnable<String> ci) {
		Log.i("yt-loom", "inject field: before videoId is read");
	}
}
