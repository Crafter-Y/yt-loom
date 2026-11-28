package sample.inject;

import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfoReturnable;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** @Inject before a constant: the id of the experiment flag the request URI depends on. */
@Mixin(InnerTubeEndpointNetworkRequest.class)
public class InjectAtConstantMixin {
	@Inject(method = "buildProtoRequestUri", at = @At(value = "CONSTANT", constant = "45616823L"))
	private void beforeFlagId(CallbackInfoReturnable<String> ci) {
		Log.i("yt-loom", "inject constant: before 45616823L");
	}
}
