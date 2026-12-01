package sample.wrap;

import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.Args;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.ModifyArgs;

@Mixin(InnerTubeEndpointNetworkRequest.class)
public class ModifyArgsMixin {
	@ModifyArgs(method = "buildProtoRequestUri", at = @At(value = "INVOKE",
			target = "Landroid/net/Uri$Builder;appendQueryParameter(Ljava/lang/String;Ljava/lang/String;)Landroid/net/Uri$Builder;",
			constant = "\"key\""))
	private void query(Args args) {
		Log.i("yt-loom", "modify args: " + args.get(0) + " with a value of " + ((String) args.get(1)).length() + " chars");
	}
}
