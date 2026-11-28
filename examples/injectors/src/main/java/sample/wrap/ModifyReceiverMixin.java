package sample.wrap;

import android.net.Uri;
import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.ModifyReceiver;

/** @ModifyReceiver chooses the object a call is made on. */
@Mixin(InnerTubeEndpointNetworkRequest.class)
public class ModifyReceiverMixin {
	@ModifyReceiver(method = "buildProtoRequestUri", at = @At(value = "INVOKE", target = "Landroid/net/Uri$Builder;build()Landroid/net/Uri;"))
	private Uri.Builder builder(Uri.Builder builder) {
		Log.i("yt-loom", "modify receiver: Uri.Builder.build()");
		return builder;
	}
}
