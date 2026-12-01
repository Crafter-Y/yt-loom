package ytloom.build.res;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public record ProjectResources(List<Resource> files, List<Resource> values) {
	public ProjectResources {
		files = List.copyOf(files);
		values = List.copyOf(values);
	}

	public boolean isEmpty() {
		return files.isEmpty() && values.isEmpty();
	}

	public List<String> filePaths() {
		return files.stream().map(Resource::path).distinct().toList();
	}

	public List<String> valuePaths() {
		return values.stream().map(Resource::path).distinct().toList();
	}

	public List<String> allPaths() {
		List<String> all = new ArrayList<>(filePaths());
		all.addAll(valuePaths());
		return all;
	}

	public static Path source(Path resDir, String path) {
		return resDir.resolve(path.substring("res/".length()));
	}

	public record Resource(String type, String name, String path) {
		public String key() {
			return type + "/" + name;
		}
	}

	public List<Resource> all() {
		List<Resource> all = new ArrayList<>(files);
		all.addAll(values);
		return all;
	}

	static String qualifiers(String path) {
		String dir = path.split("/")[1];
		int dash = dir.indexOf('-');
		return dash < 0 ? "" : dir.substring(dash + 1);
	}
}
