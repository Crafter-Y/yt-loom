package sample.inject;

import android.util.Log;
import youtube.InnerTubeRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfoReturnable;
import ytloom.api.Inject;
import ytloom.api.Mixin;

import java.util.Map;

/** @Inject before a construction (NEW): the map a request creates on first use. */
@Mixin(InnerTubeRequest.class)
public class InjectAtNewMixin {
	@Inject(method = "method_58045", at = @At(value = "NEW", target = "java/util/HashMap"))
	private void beforeMap(CallbackInfoReturnable<Map<?, ?>> ci) {
		Log.i("yt-loom", "inject new: before new HashMap()");
	}
}
