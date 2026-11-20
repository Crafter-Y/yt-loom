package ytloom.build.res;

import java.util.List;

/** The resources a project adds from {@code src/main/res}. Paths start with {@code res/}. */
public record ProjectResources(List<FileRes> files, List<ValueRes> values) {
	public ProjectResources {
		files = List.copyOf(files);
		values = List.copyOf(values);
	}

	public boolean isEmpty() {
		return files.isEmpty() && values.isEmpty();
	}

	/** A file outside {@code values*}, e.g. {@code res/drawable/ic.png} is {@code drawable/ic}. */
	public record FileRes(String type, String name, String path) {
	}

	/** An element of a {@code values*} file, e.g. {@code <string name="x">} in {@code res/values-de/strings.xml}. */
	public record ValueRes(String type, String name, String path) {
	}

	/** The qualifiers of the directory of a {@code res/<dir>/<file>} path: {@code "de"} for {@code values-de}. */
	static String qualifiers(String path) {
		String dir = path.split("/")[1];
		int dash = dir.indexOf('-');
		return dash < 0 ? "" : dir.substring(dash + 1);
	}
}
