package sample.a;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfoReturnable;
import ytloom.api.Inject;
import ytloom.api.Mixin;

/** Reads a private field, calls a protected method and writes a final field of its target; no @Shadow or @Accessor needed. */
@Mixin(WatchNextRequest.class)
public class TargetAccessMixin {
	private final WatchNextRequest target;

	public TargetAccessMixin(WatchNextRequest target) {
		this.target = target;
	}

	@Inject(method = "getRequestKey", at = @At("HEAD"))
	private void onRequestKey(CallbackInfoReturnable<String> ci) {
		String videoId = target.videoId; // private in the APK
		String valid;
		try {
			target.method_58040(); // protected: the patch adds an accessor for it
			valid = "valid";
		} catch (RuntimeException e) {
			valid = e.toString();
		}
		target.field_435879 = target.field_435879; // final in the APK: the patch makes it writable
		Log.i("yt-loom", "access " + videoId + " " + valid + " " + target.field_435879.size());
	}
}
