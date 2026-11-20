package android.content;

import android.content.res.Resources;

/** Test stand-in for the Android class; {@code android.jar} is compile-only. */
public class Context {
	private final Resources resources;
	private final String packageName;

	public Context(Resources resources, String packageName) {
		this.resources = resources;
		this.packageName = packageName;
	}

	public Resources getResources() {
		return resources;
	}

	public String getPackageName() {
		return packageName;
	}
}
