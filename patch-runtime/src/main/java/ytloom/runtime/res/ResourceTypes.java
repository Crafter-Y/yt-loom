package ytloom.runtime.res;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * How Android resource names and types are read from {@code res/}, as aapt2 does it. Shared by the build, which checks
 * a project's resources, and the patch time, which checks them against the app again: both must agree.
 */
public final class ResourceTypes {
	/** Elements in values files that declare nothing. */
	private static final Set<String> NOT_RESOURCES = new HashSet<>(Arrays.asList("eat-comment", "skip", "public"));

	private ResourceTypes() {
	}

	/** Whether a child element of {@code <resources>} declares a resource. */
	public static boolean declaresResource(String tag) {
		return !NOT_RESOURCES.contains(tag);
	}

	/** The resource type a values element declares; {@code typeAttribute} is its {@code type} attribute, may be null. */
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

	/** The resource name of a file: {@code res/drawable/x.9.png} or {@code x.9.png} → {@code x}. */
	public static String fileName(String path) {
		String file = path.substring(path.lastIndexOf('/') + 1);
		int dot = file.indexOf('.');
		return dot < 0 ? file : file.substring(0, dot);
	}
}
