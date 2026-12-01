package ytloom.build;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public final class Dirs {
	private Dirs() {
	}

	public static void deleteRecursively(Path path) throws IOException {
		if (!Files.exists(path)) return;
		List<Path> all;
		try (Stream<Path> walk = Files.walk(path)) {
			all = walk.sorted(Comparator.reverseOrder()).toList();
		}
		for (Path p : all) Files.deleteIfExists(p);
	}
}
