package ytloom.runtime.res;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class ResourceTypes {
	private static final Set<String> NOT_RESOURCES = new HashSet<>(Arrays.asList("eat-comment", "skip", "public"));

	private ResourceTypes() {
	}

	public static boolean declaresResource(String tag) {
		return !NOT_RESOURCES.contains(tag);
	}

	public static String valueType(String tag, String typeAttribute) {
		switch (tag) {
			case "item":
				return typeAttribute == null ? "" : typeAttribute;
			case "string-array":
			case "integer-array":
				return "array";
			case "declare-styleable":
				return "styleable";
			default:
				return tag;
		}
	}

	public static String fileName(String path) {
		String file = path.substring(path.lastIndexOf('/') + 1);
		int dot = file.indexOf('.');
		return dot < 0 ? file : file.substring(0, dot);
	}
}
