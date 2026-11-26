package sample;

import android.util.Log;
import android.widget.Toast;
import com.google.android.apps.youtube.app.watchwhile.MainActivity;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.LoomResources;
import ytloom.api.Mixin;

/** Uses the resources from src/main/res whenever the main activity resumes. */
@Mixin(MainActivity.class)
public class ResourceMixin {
	private final MainActivity activity;

	public ResourceMixin(MainActivity activity) {
		this.activity = activity;
	}

	@Inject(method = "onResume", at = @At("HEAD"))
	private void onResume(CallbackInfo ci) {
		String hello = activity.getString(LoomResources.id(activity, "string", "sample_hello"));
		Toast.makeText(activity, hello, Toast.LENGTH_LONG).show();
		Log.i("yt-loom", "resources icon=" + activity.getDrawable(LoomResources.id(activity, "drawable", "sample_icon")));
	}
}
