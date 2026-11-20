package android.content.res;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Test stand-in for the Android class: looks names up in a map and records every lookup. */
public class Resources {
	private final Map<String, Integer> ids;
	public final List<String> lookups = new ArrayList<>();

	public Resources(Map<String, Integer> ids) {
		this.ids = ids;
	}

	public int getIdentifier(String name, String defType, String defPackage) {
		lookups.add(defPackage + ":" + defType + "/" + name);
		return ids.getOrDefault(defType + "/" + name, 0);
	}
}
