package sample.modify;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.ModifyExpressionValue;

/** @ModifyExpressionValue on a call's result; a handler may also take the target's parameters, here videoId. */
@Mixin(WatchNextRequest.class)
public class ModifyExpressionValueMixin {
	@ModifyExpressionValue(method = "setVideoId", at = @At(value = "INVOKE", target = "Ljava/lang/Object;getClass()Ljava/lang/Class;"))
	private Class<?> nullCheck(Class<?> type, String videoId) {
		Log.i("yt-loom", "modify expression value: setVideoId(" + videoId + ")");
		return type;
	}
}
