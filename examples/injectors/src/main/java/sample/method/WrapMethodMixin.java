package sample.method;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.Mixin;
import ytloom.api.Operation;
import ytloom.api.WrapMethod;

/** @WrapMethod wraps a whole method; original.call(…) runs its body. */
@Mixin(WatchNextRequest.class)
public class WrapMethodMixin {
	@WrapMethod(method = "setParams")
	private void wrap(String params, Operation<Void> original) {
		Log.i("yt-loom", "wrap method: setParams");
		original.call(params);
	}
}
