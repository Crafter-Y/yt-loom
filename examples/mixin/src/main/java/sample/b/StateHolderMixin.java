package sample.b;

import android.util.Log;
import unnamed.Class_39444;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** Logs the call setVideoId makes; with setVideoId cancelled, this never logs. Class and method have no names yet. */
@Mixin(Class_39444.class)
public class StateHolderMixin {
	public StateHolderMixin(Class_39444 target) {
	}

	@Inject(method = "method_83178", at = @At("HEAD"))
	private void onSet(String videoId, CallbackInfo ci) {
		Log.i("yt-loom", "holder " + videoId);
	}
}
