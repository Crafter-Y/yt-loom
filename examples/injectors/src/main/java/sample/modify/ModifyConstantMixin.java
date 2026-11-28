package sample.modify;

import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.ModifyExpressionValue;

/** @ModifyExpressionValue on a constant, here the request content type; for numbers the build checks how the constant is used. */
@Mixin(InnerTubeEndpointNetworkRequest.class)
public class ModifyConstantMixin {
	@ModifyExpressionValue(method = "method_206076", at = @At(value = "CONSTANT", constant = "\"application/x-protobuf\""))
	private String contentType(String type) {
		Log.i("yt-loom", "modify constant: " + type);
		return type;
	}
}
