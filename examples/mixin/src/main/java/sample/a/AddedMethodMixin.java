package sample.a;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.Add;
import ytloom.api.Mixin;
import ytloom.api.Operation;

import java.util.Map;

/** Adds Runnable and an override of the inherited method_58045 to WatchNextRequest; the override still calls super. */
@Mixin(value = WatchNextRequest.class, implement = Runnable.class)
public class AddedMethodMixin {
	private final WatchNextRequest target;

	public AddedMethodMixin(WatchNextRequest target) {
		this.target = target;
	}

	@Add(method = "method_58045")
	private Map<?, ?> headers(Operation<Map<?, ?>> superCall) {
		((Runnable) (Object) target).run();
		return superCall.call();
	}

	@Add(method = "run")
	private void run() {
		Log.i("yt-loom", "added run " + target.videoId);
	}
}
