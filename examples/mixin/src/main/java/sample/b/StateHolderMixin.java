package sample.b;

import android.util.Log;
import unnamed.Class_39444;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.Mixin;

@Mixin(Class_39444.class)
public class StateHolderMixin {
	@Inject(method = "method_83178", at = @At("HEAD"))
	private static void onSet(String videoId, CallbackInfo ci) {
		Log.i("yt-loom", "holder " + videoId);
	}
}
