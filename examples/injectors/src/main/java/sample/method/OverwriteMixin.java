package sample.method;

import android.util.Log;
import youtube.WatchNextRequest;
import ytloom.api.Mixin;
import ytloom.api.Overwrite;

/** @Overwrite replaces a body: this request check now only logs. */
@Mixin(WatchNextRequest.class)
public class OverwriteMixin {
	@Overwrite(method = "method_58040")
	private void check() {
		Log.i("yt-loom", "overwrite: request check skipped");
	}
}
