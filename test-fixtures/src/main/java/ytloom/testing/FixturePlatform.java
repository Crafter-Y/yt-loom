package ytloom.testing;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

public final class FixturePlatform {
	private static final List<String> MODULES = List.of("java.base", "java.logging", "java.xml");

	private FixturePlatform() {
	}

	public static synchronized Path jar(Path dir) {
		Path jar = dir.resolve("platform.jar");
		if (Files.isRegularFile(jar)) return jar;
		try {
			Files.createDirectories(dir);
			Path tmp = Files.createTempFile(dir, "platform", ".tmp");
			FileSystem jrt = FileSystems.getFileSystem(URI.create("jrt:/"));
			try (OutputStream out = Files.newOutputStream(tmp); JarOutputStream jarOut = new JarOutputStream(out)) {
				for (String module : MODULES) {
					Path root = jrt.getPath("modules", module);
					try (Stream<Path> files = Files.walk(root)) {
						for (Iterator<Path> it = files.iterator(); it.hasNext(); ) {
							Path file = it.next();
							String name = root.relativize(file).toString();
							if (!name.endsWith(".class") || name.equals("module-info.class")) continue;
							jarOut.putNextEntry(new JarEntry(name));
							jarOut.write(Files.readAllBytes(file));
							jarOut.closeEntry();
						}
					}
				}
			}
			Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING);
			return jar;
		} catch (IOException e) {
			throw new UncheckedIOException("Could not write the fixture platform jar to " + dir, e);
		}
	}
}
