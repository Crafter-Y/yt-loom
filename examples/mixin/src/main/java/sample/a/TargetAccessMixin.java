package sample.a;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfoReturnable;
import ytloom.api.Inject;
import ytloom.api.Mixin;

@Mixin(WatchNextRequest.class)
public class TargetAccessMixin {
	private final WatchNextRequest target;

	public TargetAccessMixin(WatchNextRequest target) {
		this.target = target;
	}

	@Inject(method = "getRequestKey", at = @At("HEAD"))
	private void onRequestKey(CallbackInfoReturnable<String> ci) {
		String videoId = target.videoId;
		String valid;
		try {
			target.method_58040();
			valid = "valid";
		} catch (RuntimeException e) {
			valid = e.toString();
		}
		target.field_435879 = target.field_435879;
		Log.i("yt-loom", "access " + videoId + " " + valid + " " + target.field_435879.size());
	}
}
