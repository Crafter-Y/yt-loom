package sample.wrap;

import android.net.Uri;
import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.Redirect;

/** @Redirect replaces a call; this one makes the same call itself. */
@Mixin(InnerTubeEndpointNetworkRequest.class)
public class RedirectMixin {
	@Redirect(method = "buildProtoRequestUri", at = @At(value = "INVOKE", target = "Landroid/net/Uri;toString()Ljava/lang/String;"))
	private String asText(Uri uri) {
		Log.i("yt-loom", "redirect: Uri.toString()");
		return uri.toString();
	}
}
