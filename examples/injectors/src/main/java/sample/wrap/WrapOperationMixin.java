package sample.wrap;

import android.net.Uri;
import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.Operation;
import ytloom.api.WrapOperation;

/** @WrapOperation around a call; original.call(receiver, arguments…) makes it. */
@Mixin(InnerTubeEndpointNetworkRequest.class)
public class WrapOperationMixin {
	@WrapOperation(method = "buildProtoRequestUri", at = @At(value = "INVOKE", target = "Landroid/net/Uri;buildUpon()Landroid/net/Uri$Builder;"))
	private Uri.Builder buildUpon(Uri base, Operation<Uri.Builder> original) {
		Log.i("yt-loom", "wrap operation: " + base.getHost());
		return original.call(base);
	}
}
