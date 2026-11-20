package ytloom.api;

import android.content.Context;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Looks up resource IDs by name at runtime. IDs are assigned when the patcher rebuilds the APK and differ per YouTube
 * version, so they cannot be compile-time constants.
 */
public final class LoomResources {
	private static final Map<String, Integer> IDS = new ConcurrentHashMap<>();

	private LoomResources() {
	}

	/**
	 * @param type resource type, e.g. {@code "drawable"} or {@code "string"}
	 * @throws IllegalArgumentException if the app has no such resource
	 */
	public static int id(Context context, String type, String name) {
		String key = type + '/' + name;
		Integer cached = IDS.get(key);
		if (cached != null) return cached;
		int id = context.getResources().getIdentifier(name, type, context.getPackageName());
		if (id == 0) throw new IllegalArgumentException(key + " not found");
		IDS.put(key, id);
		return id;
	}
}
