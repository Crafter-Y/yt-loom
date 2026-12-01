package ytloom.api;

import android.content.Context;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Looks up resource IDs by name; they differ per version, so they are never compile-time constants. */
public final class LoomResources {
	private static final Map<String, Integer> IDS = new ConcurrentHashMap<>();

	private LoomResources() {
	}

	/** The ID of resource {@code type/name}, e.g. {@code id(context, "string", "my_title")}; throws if absent. */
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
