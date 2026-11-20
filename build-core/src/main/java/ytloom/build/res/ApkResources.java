package ytloom.build.res;

import ytloom.build.LoomBuildException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The resource names ({@code type/name}) of an APK, read with {@code aapt2 dump resources}. */
public final class ApkResources {
	private static final Pattern RESOURCE = Pattern.compile("^\\s+resource 0x[0-9a-f]{8} ([^/\\s]+)/(\\S+)");

	private final Set<String> all;

	private ApkResources(Set<String> all) {
		this.all = Set.copyOf(all);
	}

	/** @param cacheFile holds the sorted names; reused when present, so callers name it after the APK's MD5 */
	public static ApkResources read(Path aapt2, Path apk, Path cacheFile) {
		try {
			if (Files.isRegularFile(cacheFile)) return new ApkResources(new TreeSet<>(Files.readAllLines(cacheFile)));
			Set<String> names = dump(aapt2, apk);
			Path parent = cacheFile.toAbsolutePath().getParent();
			Files.createDirectories(parent);
			Path tmp = Files.createTempFile(parent, cacheFile.getFileName().toString(), ".tmp");
			Files.write(tmp, names);
			Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			return new ApkResources(names);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static Set<String> dump(Path aapt2, Path apk) throws IOException {
		Path stderr = Files.createTempFile("aapt2", ".err");
		try {
			Process process = new ProcessBuilder(aapt2.toString(), "dump", "resources", apk.toString())
					.redirectError(stderr.toFile())
					.start();
			Set<String> names = new TreeSet<>();
			try (BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
				String line;
				while ((line = out.readLine()) != null) {
					Matcher m = RESOURCE.matcher(line);
					if (m.find()) names.add(m.group(1) + "/" + m.group(2));
				}
			}
			int exit = process.waitFor();
			if (exit != 0) {
				throw new LoomBuildException(List.of("aapt2 dump resources " + apk + " failed (exit " + exit + "):\n"
						+ Files.readString(stderr)));
			}
			return names;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted while reading resources of " + apk, e);
		} finally {
			Files.deleteIfExists(stderr);
		}
	}

	public boolean contains(String type, String name) {
		return all.contains(type + "/" + name);
	}

	/** All {@code type/name} entries. */
	public Set<String> all() {
		return all;
	}
}
