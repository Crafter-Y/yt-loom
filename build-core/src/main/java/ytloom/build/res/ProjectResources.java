package ytloom.build.res;

import java.nio.file.Path;
import java.util.ArrayList;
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

	/** The paths of the file resources, each once. */
	public List<String> filePaths() {
		return files.stream().map(FileRes::path).distinct().toList();
	}

	/** The paths of the values files, each once (a file declares several values). */
	public List<String> valuePaths() {
		return values.stream().map(ValueRes::path).distinct().toList();
	}

	/** Every path to ship: {@link #filePaths()}, then {@link #valuePaths()}. */
	public List<String> allPaths() {
		List<String> all = new ArrayList<>(filePaths());
		all.addAll(valuePaths());
		return all;
	}

	/** The project file of a {@code res/<dir>/<file>} path, in {@code resDir} ({@code src/main/res}). */
	public static Path source(Path resDir, String path) {
		return resDir.resolve(path.substring("res/".length()));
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
