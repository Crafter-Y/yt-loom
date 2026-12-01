package ytloom.build;

import org.objectweb.asm.ClassReader;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ClassFiles {
	private ClassFiles() {
	}

	public interface ClassConsumer {
		void accept(byte[] bytes) throws IOException;
	}

	public static void forEach(Path root, ClassConsumer consumer) {
		try {
			if (Files.isDirectory(root)) {
				List<Path> files;
				try (Stream<Path> walk = Files.walk(root)) {
					files = walk.filter(p -> p.toString().endsWith(".class") && !p.getFileName().toString().equals("module-info.class")).sorted().toList();
				}
				for (Path file : files) consumer.accept(Files.readAllBytes(file));
			} else if (Files.isRegularFile(root)) {
				try (ZipFile zip = new ZipFile(root.toFile())) {
					List<? extends ZipEntry> entries = zip.stream().filter(e -> e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/") && !e.getName().endsWith("module-info.class"))
							.sorted(Comparator.comparing(ZipEntry::getName)).toList();
					for (ZipEntry entry : entries) {
						try (var in = zip.getInputStream(entry)) {
							consumer.accept(in.readAllBytes());
						}
					}
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read classes from " + root, e);
		}
	}

	public static Map<String, byte[]> read(List<Path> roots) {
		return read(roots, name -> true);
	}

	public static Map<String, byte[]> read(List<Path> roots, Predicate<String> filter) {
		Map<String, byte[]> classes = new TreeMap<>();
		for (Path root : roots) {
			forEach(root, bytes -> {
				String name = new ClassReader(bytes).getClassName();
				if (filter.test(name)) classes.putIfAbsent(name, bytes);
			});
		}
		return classes;
	}
}
