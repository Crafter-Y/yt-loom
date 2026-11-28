package sample.modify;

import android.util.Log;
import youtube.InnerTubeEndpointNetworkRequest;
import ytloom.api.At;
import ytloom.api.Mixin;
import ytloom.api.ModifyExpressionValue;

/** Sees one experiment flag, picked by its id (constant); returning something else would force the flag. */
@Mixin(InnerTubeEndpointNetworkRequest.class)
public class FlagOverrideMixin {
	@ModifyExpressionValue(method = "buildProtoRequestUri",
			at = @At(value = "INVOKE", target = "Lyoutube/ExperimentFlags;getBoolean(J)Z", constant = "45616823L"))
	private boolean flag(boolean enabled) {
		Log.i("yt-loom", "flag 45616823: " + enabled);
		return enabled;
	}
}
