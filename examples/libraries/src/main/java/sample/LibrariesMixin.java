package sample;

import android.util.Log;
import com.google.gson.Gson;
import okhttp3.HttpUrl;
import youtube.WatchNextRequest;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.Mixin;

import java.util.Collections;

/** Logs every opened video as JSON (Gson) with its watch URL (OkHttp). */
@Mixin(WatchNextRequest.class)
public class LibrariesMixin {
	private static final Gson GSON = new Gson();

	public LibrariesMixin(WatchNextRequest target) {
	}

	@Inject(method = "setVideoId", at = @At("HEAD"))
	private void onSetVideoId(String videoId, CallbackInfo ci) {
		HttpUrl url = HttpUrl.get("https://www.youtube.com/watch").newBuilder().addQueryParameter("v", videoId).build();
		Log.i("yt-loom", GSON.toJson(Collections.singletonMap("watch", url.toString())));
	}
}
