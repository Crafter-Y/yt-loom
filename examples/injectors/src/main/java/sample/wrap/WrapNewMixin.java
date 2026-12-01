package sample.wrap;

import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.Operation;
import ytloom.api.WrapOperation;

import java.util.HashMap;

@Mixin(InnerTubeEndpointNetworkRequest.class)
public class WrapNewMixin {
	@WrapOperation(method = "method_206076", at = @At(value = "NEW", target = "java/util/HashMap"))
	private HashMap<?, ?> make(Operation<HashMap<?, ?>> original) {
		Log.i("yt-loom", "wrap new: new HashMap()");
		return original.call();
	}
}
