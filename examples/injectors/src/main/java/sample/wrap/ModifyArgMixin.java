package sample.wrap;

import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.ModifyArg;

/** @ModifyArg replaces one argument of a call, here picked by its constant argument "youtubei/v1". */
@Mixin(InnerTubeEndpointNetworkRequest.class)
public class ModifyArgMixin {
	@ModifyArg(method = "buildProtoRequestUri", at = @At(value = "INVOKE",
			target = "Landroid/net/Uri$Builder;appendEncodedPath(Ljava/lang/String;)Landroid/net/Uri$Builder;", constant = "\"youtubei/v1\""), index = 0)
	private String path(String path) {
		Log.i("yt-loom", "modify arg: " + path);
		return path;
	}
}
