package sample.a;

import android.util.Log;
import android.widget.Toast;
import com.google.android.apps.youtube.app.watchwhile.MainActivity;
import ytloom.api.At;
import ytloom.api.CallbackInfo;
import ytloom.api.Inject;
import ytloom.api.LoomResources;
import ytloom.api.Mixin;

/** Looks up the sample's own resources whenever the main activity resumes: logs them and shows the string. */
@Mixin(MainActivity.class)
public class ResourceMixin {
	private final MainActivity activity;

	public ResourceMixin(MainActivity activity) {
		this.activity = activity;
	}

	@Inject(method = "onResume", at = @At("HEAD"))
	private void onResume(CallbackInfo ci) {
		int icon = LoomResources.id(activity, "drawable", "sample_icon");
		int hello = LoomResources.id(activity, "string", "sample_hello");
		String text = activity.getString(hello);
		Log.i("yt-loom", "resources icon=0x" + Integer.toHexString(icon) + " loaded=" + (activity.getDrawable(icon) != null)
				+ " hello=0x" + Integer.toHexString(hello) + " text=" + text);
		Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
	}
}
