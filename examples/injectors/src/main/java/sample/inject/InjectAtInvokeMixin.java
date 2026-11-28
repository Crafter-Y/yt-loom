package sample.inject;

import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfoReturnable;
import ytloom.api.Inject;
import ytloom.api.Mixin;
import ytloom.api.Slice;

/** @Inject after a call (shift AFTER): the first TextUtils.isEmpty (ordinal 0) before the first Set.iterator() (@Slice). */
@Mixin(InnerTubeEndpointNetworkRequest.class)
public class InjectAtInvokeMixin {
	@Inject(method = "buildProtoRequestUri",
			at = @At(value = "INVOKE", target = "Landroid/text/TextUtils;isEmpty(Ljava/lang/CharSequence;)Z", ordinal = 0, shift = At.Shift.AFTER),
			slice = @Slice(to = @At(value = "INVOKE", target = "Ljava/util/Set;iterator()Ljava/util/Iterator;")))
	private void afterIsEmpty(CallbackInfoReturnable<String> ci) {
		Log.i("yt-loom", "inject invoke: after TextUtils.isEmpty");
	}
}
