package sample.modify;

import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.ModifyReturnValue;

/** @ModifyReturnValue gets the returned request URI and returns the one to use. */
@Mixin(InnerTubeEndpointNetworkRequest.class)
public class ModifyReturnValueMixin {
	@ModifyReturnValue(method = "buildProtoRequestUri", at = @At("RETURN"))
	private String uri(String uri) {
		Log.i("yt-loom", "modify return value: " + uri.substring(0, uri.indexOf('?') < 0 ? uri.length() : uri.indexOf('?')));
		return uri;
	}
}
